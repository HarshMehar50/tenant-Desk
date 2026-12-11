package org.example.tenatdesk.ticket.dto;

import org.example.tenatdesk.ticket.Ticket;
import org.example.tenatdesk.ticket.TicketPriority;
import org.example.tenatdesk.ticket.TicketStatus;
import org.example.tenatdesk.user.dto.UserSummary;

import java.time.Instant;
import java.util.UUID;

public record TicketResponse(
        UUID id,
        long number,
        String subject,
        String description,
        TicketStatus status,
        TicketPriority priority,
        UserSummary requester,
        UserSummary assignee,
        Instant resolvedAt,
        Instant createdAt,
        Instant updatedAt,
        long version) {

    /** Must be called inside the transaction (requester/assignee are lazy). */
    public static TicketResponse from(Ticket ticket) {
        return new TicketResponse(
                ticket.getId(),
                ticket.getNumber(),
                ticket.getSubject(),
                ticket.getDescription(),
                ticket.getStatus(),
                ticket.getPriority(),
                UserSummary.from(ticket.getRequester()),
                UserSummary.from(ticket.getAssignee()),
                ticket.getResolvedAt(),
                ticket.getCreatedAt(),
                ticket.getUpdatedAt(),
                ticket.getVersion());
    }
}
