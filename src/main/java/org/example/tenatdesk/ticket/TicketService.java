package org.example.tenatdesk.ticket;

import org.example.tenatdesk.common.metrics.TenantDeskMetrics;
import org.example.tenatdesk.audit.AuditAction;
import org.example.tenatdesk.audit.AuditEventResponse;
import org.example.tenatdesk.audit.AuditService;
import org.example.tenatdesk.common.error.ApiException;
import org.example.tenatdesk.common.error.ConflictException;
import org.example.tenatdesk.common.error.ErrorCode;
import org.example.tenatdesk.common.error.ResourceNotFoundException;
import org.example.tenatdesk.ticket.dto.AssignTicketRequest;
import org.example.tenatdesk.ticket.dto.CommentRequest;
import org.example.tenatdesk.ticket.dto.CommentResponse;
import org.example.tenatdesk.ticket.dto.CreateTicketRequest;
import org.example.tenatdesk.ticket.dto.TicketResponse;
import org.example.tenatdesk.ticket.dto.UpdateTicketRequest;
import org.example.tenatdesk.user.Role;
import org.example.tenatdesk.user.User;
import org.example.tenatdesk.user.UserRepository;
import org.example.tenatdesk.user.UserService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Ticket rules. Tenant isolation is handled by RLS; this class handles who may do what <em>inside</em>
 * a company:
 * <ul>
 *   <li>CUSTOMER: creates tickets for themselves, sees only their own (others look like 404),
 *       adds public replies, never sees internal notes. Replying to a RESOLVED ticket reopens it.</li>
 *   <li>AGENT / ADMIN: see everything, update, assign, add internal notes, view history.</li>
 *   <li>ADMIN: delete.</li>
 * </ul>
 * Methods return DTOs, built inside the transaction because requester/assignee are lazy.
 */
@Service
@Transactional(readOnly = true)
public class TicketService {

    static final String AUDIT_ENTITY = "TICKET";
    static final Set<String> SORTABLE = Set.of("number", "createdAt", "updatedAt");

    private final TicketRepository tickets;
    private final TicketCommentRepository comments;
    private final TicketNumberAllocator numbers;
    private final UserService userService;
    private final UserRepository users;
    private final AuditService audit;
    private final Clock clock;
    private final TenantDeskMetrics metrics;

    public TicketService(TicketRepository tickets, TicketCommentRepository comments, TicketNumberAllocator numbers,
                         UserService userService, UserRepository users, AuditService audit, Clock clock,
                         TenantDeskMetrics metrics) {
        this.metrics = metrics;
        this.tickets = tickets;
        this.comments = comments;
        this.numbers = numbers;
        this.userService = userService;
        this.users = users;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public TicketResponse create(CreateTicketRequest request) {
        User actor = userService.currentUser();
        User requester = resolveRequester(request.requesterId(), actor);
        TicketPriority priority = request.priority() != null ? request.priority() : TicketPriority.NORMAL;

        Ticket ticket = tickets.save(new Ticket(numbers.next(), request.subject().strip(),
                request.description().strip(), priority, requester));
        audit.record(AuditAction.TICKET_CREATED, AUDIT_ENTITY, ticket.getId());
        metrics.ticketCreated(priority.name());
        return TicketResponse.from(ticket);
    }

    public Page<TicketResponse> list(TicketFilter filter, Pageable pageable) {
        validateSort(pageable.getSort());
        User viewer = userService.currentUser();
        return tickets.findAll(TicketSpecifications.visibleTo(viewer, filter), pageable).map(TicketResponse::from);
    }

    public TicketResponse get(long number) {
        return TicketResponse.from(loadVisible(number, userService.currentUser()));
    }

    /** Staff only (checked by the controller). Each changed field becomes one audit event. */
    @Transactional
    public TicketResponse update(long number, UpdateTicketRequest request) {
        Ticket ticket = loadVisible(number, userService.currentUser());
        if (request.version() != null && request.version() != ticket.getVersion()) {
            throw new ConflictException("Ticket #%d was changed by someone else (current version %d); reload and retry"
                    .formatted(number, ticket.getVersion()));
        }
        if (request.status() != null) {
            TicketStatus before = ticket.getStatus();
            ticket.changeStatus(request.status(), clock.instant());
            audit.recordChange(AuditAction.TICKET_UPDATED, AUDIT_ENTITY, ticket.getId(), "status", before, ticket.getStatus());
        }
        boolean otherChanges = request.subject() != null || request.description() != null || request.priority() != null;
        if (otherChanges) {
            ticket.ensureNotClosed();
        }
        if (request.subject() != null) {
            String subject = request.subject().strip();
            audit.recordChange(AuditAction.TICKET_UPDATED, AUDIT_ENTITY, ticket.getId(), "subject", ticket.getSubject(), subject);
            ticket.setSubject(subject);
        }
        if (request.description() != null) {
            String description = request.description().strip();
            audit.recordChange(AuditAction.TICKET_UPDATED, AUDIT_ENTITY, ticket.getId(), "description",
                    ticket.getDescription(), description);
            ticket.setDescription(description);
        }
        if (request.priority() != null) {
            audit.recordChange(AuditAction.TICKET_UPDATED, AUDIT_ENTITY, ticket.getId(), "priority",
                    ticket.getPriority(), request.priority());
            ticket.setPriority(request.priority());
        }
        tickets.flush();   // so the response shows the new version and updatedAt
        return TicketResponse.from(ticket);
    }

    /** Staff only. The assignee must be an enabled ADMIN or AGENT of this company; null unassigns. */
    @Transactional
    public TicketResponse assign(long number, AssignTicketRequest request) {
        Ticket ticket = loadVisible(number, userService.currentUser());
        ticket.ensureNotClosed();
        User assignee = request.assigneeId() == null ? null : loadAssignable(request.assigneeId());

        UUID before = ticket.getAssignee() == null ? null : ticket.getAssignee().getId();
        UUID after = assignee == null ? null : assignee.getId();
        audit.recordChange(AuditAction.TICKET_ASSIGNED, AUDIT_ENTITY, ticket.getId(), "assignee", before, after);
        ticket.setAssignee(assignee);
        tickets.flush();
        return TicketResponse.from(ticket);
    }

    /** Admin only. Comments go with it (ON DELETE CASCADE); the audit history stays. */
    @Transactional
    public void delete(long number) {
        Ticket ticket = loadVisible(number, userService.currentUser());
        audit.record(AuditAction.TICKET_DELETED, AUDIT_ENTITY, ticket.getId());
        tickets.delete(ticket);
    }

    public List<CommentResponse> comments(long number) {
        User viewer = userService.currentUser();
        Ticket ticket = loadVisible(number, viewer);
        List<TicketComment> visible = isStaff(viewer)
                ? comments.findByTicketOrderByCreatedAtAsc(ticket)
                : comments.findByTicketAndInternalFalseOrderByCreatedAtAsc(ticket);
        return visible.stream().map(CommentResponse::from).toList();
    }

    @Transactional
    public CommentResponse addComment(long number, CommentRequest request) {
        User author = userService.currentUser();
        Ticket ticket = loadVisible(number, author);
        ticket.ensureNotClosed();
        if (request.internal() && !isStaff(author)) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Only staff can add internal notes");
        }

        TicketComment comment = comments.save(
                new TicketComment(ticket, author, request.body().strip(), request.internal()));
        audit.recordChange(AuditAction.COMMENT_ADDED, AUDIT_ENTITY, ticket.getId(),
                request.internal() ? "internalNote" : "reply", null, comment.getId());

        // the customer answered a solved ticket: it needs attention again
        if (!isStaff(author) && ticket.getStatus() == TicketStatus.RESOLVED) {
            ticket.changeStatus(TicketStatus.OPEN, clock.instant());
            audit.recordChange(AuditAction.TICKET_UPDATED, AUDIT_ENTITY, ticket.getId(), "status",
                    TicketStatus.RESOLVED, TicketStatus.OPEN);
        }
        return CommentResponse.from(comment);
    }

    /** Staff only. Oldest first. */
    public List<AuditEventResponse> history(long number) {
        Ticket ticket = loadVisible(number, userService.currentUser());
        return audit.historyOf(AUDIT_ENTITY, ticket.getId()).stream().map(AuditEventResponse::from).toList();
    }

    // --- helpers -------------------------------------------------------------------------------

    /** Customers get 404 for other people's tickets, so they can't even learn that a number exists. */
    private Ticket loadVisible(long number, User viewer) {
        Ticket ticket = tickets.findByNumber(number)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket", number));
        if (!isStaff(viewer) && !ticket.isRequestedBy(viewer)) {
            throw new ResourceNotFoundException("Ticket", number);
        }
        return ticket;
    }

    private User resolveRequester(UUID requesterId, User actor) {
        if (requesterId == null || requesterId.equals(actor.getId())) {
            return actor;
        }
        if (!isStaff(actor)) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Customers can only open tickets for themselves");
        }
        return users.findById(requesterId)
                .filter(User::isEnabled)
                .orElseThrow(() -> new ApiException(ErrorCode.BAD_REQUEST, "Requester must be an active user"));
    }

    /** Another company's user isn't visible through RLS, so it fails exactly like a missing one. */
    private User loadAssignable(UUID userId) {
        return users.findById(userId)
                .filter(User::isEnabled)
                .filter(TicketService::isStaff)
                .orElseThrow(() -> new ApiException(ErrorCode.BAD_REQUEST,
                        "Assignee must be an active agent or admin of this company"));
    }

    private static boolean isStaff(User user) {
        return user.getRole() != Role.CUSTOMER;
    }

    private static void validateSort(Sort sort) {
        for (Sort.Order order : sort) {
            if (!SORTABLE.contains(order.getProperty())) {
                throw new ApiException(ErrorCode.BAD_REQUEST,
                        "Cannot sort by '%s'; use one of %s".formatted(order.getProperty(), SORTABLE));
            }
        }
    }
}
