package org.example.tenatdesk.ticket;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.example.tenatdesk.common.error.ConflictException;
import org.example.tenatdesk.tenant.TenantScopedEntity;
import org.example.tenatdesk.user.User;

import java.time.Instant;

@Entity
@Table(name = "tickets")
public class Ticket extends TenantScopedEntity {

    /** Per-company sequence: #1, #2, ... (see TicketNumberAllocator). */
    @Column(nullable = false, updatable = false)
    private long number;

    @Column(nullable = false, length = 200)
    private String subject;

    @Column(nullable = false)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TicketStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TicketPriority priority;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requester_id", nullable = false, updatable = false)
    private User requester;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assignee_id")
    private User assignee;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    protected Ticket() {
    }

    public Ticket(long number, String subject, String description, TicketPriority priority, User requester) {
        this.number = number;
        this.subject = subject;
        this.description = description;
        this.priority = priority;
        this.requester = requester;
        this.status = TicketStatus.OPEN;
    }

    /** Enforces the lifecycle: CLOSED is final; resolvedAt follows the RESOLVED state. */
    public void changeStatus(TicketStatus next, Instant now) {
        if (status == next) {
            return;
        }
        if (status == TicketStatus.CLOSED) {
            throw new ConflictException("Ticket #%d is closed and can't be changed".formatted(number));
        }
        if (next == TicketStatus.RESOLVED) {
            resolvedAt = now;
        } else if (next != TicketStatus.CLOSED) {
            resolvedAt = null;   // reopened
        }
        status = next;
    }

    public void ensureNotClosed() {
        if (status == TicketStatus.CLOSED) {
            throw new ConflictException("Ticket #%d is closed and can't be changed".formatted(number));
        }
    }

    public boolean isRequestedBy(User user) {
        return requester.getId().equals(user.getId());
    }

    public long getNumber() {
        return number;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public TicketStatus getStatus() {
        return status;
    }

    public TicketPriority getPriority() {
        return priority;
    }

    public void setPriority(TicketPriority priority) {
        this.priority = priority;
    }

    public User getRequester() {
        return requester;
    }

    public User getAssignee() {
        return assignee;
    }

    public void setAssignee(User assignee) {
        this.assignee = assignee;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }
}
