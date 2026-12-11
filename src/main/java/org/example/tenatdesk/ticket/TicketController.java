package org.example.tenatdesk.ticket;

import jakarta.validation.Valid;
import org.example.tenatdesk.audit.AuditEventResponse;
import org.example.tenatdesk.common.web.PageResponse;
import org.example.tenatdesk.ticket.dto.AssignTicketRequest;
import org.example.tenatdesk.ticket.dto.CommentRequest;
import org.example.tenatdesk.ticket.dto.CommentResponse;
import org.example.tenatdesk.ticket.dto.CreateTicketRequest;
import org.example.tenatdesk.ticket.dto.TicketResponse;
import org.example.tenatdesk.ticket.dto.UpdateTicketRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.UUID;

/**
 * Tickets are addressed by their per-company number: {@code /api/tickets/42} is ticket #42 of the
 * caller's company. Customer-vs-staff visibility rules are in {@link TicketService}.
 */
@RestController
@RequestMapping("/api/tickets")
public class TicketController {

    private static final String STAFF = "hasAnyRole('ADMIN', 'AGENT')";

    private final TicketService ticketService;

    public TicketController(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    @PostMapping
    ResponseEntity<TicketResponse> create(@Valid @RequestBody CreateTicketRequest request) {
        TicketResponse ticket = ticketService.create(request);
        return ResponseEntity.created(URI.create("/api/tickets/" + ticket.number())).body(ticket);
    }

    @GetMapping
    PageResponse<TicketResponse> list(
            @RequestParam(required = false) List<TicketStatus> status,
            @RequestParam(required = false) List<TicketPriority> priority,
            @RequestParam(required = false) String assignee,
            @RequestParam(required = false) UUID requesterId,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        TicketFilter filter = new TicketFilter(status, priority, assignee, requesterId, q);
        return PageResponse.from(ticketService.list(filter, pageable), ticket -> ticket);
    }

    @GetMapping("/{number}")
    TicketResponse get(@PathVariable long number) {
        return ticketService.get(number);
    }

    @PatchMapping("/{number}")
    @PreAuthorize(STAFF)
    TicketResponse update(@PathVariable long number, @Valid @RequestBody UpdateTicketRequest request) {
        return ticketService.update(number, request);
    }

    @PutMapping("/{number}/assignee")
    @PreAuthorize(STAFF)
    TicketResponse assign(@PathVariable long number, @RequestBody AssignTicketRequest request) {
        return ticketService.assign(number, request);
    }

    @DeleteMapping("/{number}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable long number) {
        ticketService.delete(number);
    }

    @GetMapping("/{number}/comments")
    List<CommentResponse> comments(@PathVariable long number) {
        return ticketService.comments(number);
    }

    @PostMapping("/{number}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    CommentResponse addComment(@PathVariable long number, @Valid @RequestBody CommentRequest request) {
        return ticketService.addComment(number, request);
    }

    @GetMapping("/{number}/history")
    @PreAuthorize(STAFF)
    List<AuditEventResponse> history(@PathVariable long number) {
        return ticketService.history(number);
    }
}
