package org.example.tenatdesk.ticket.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.example.tenatdesk.ticket.TicketPriority;
import org.example.tenatdesk.ticket.TicketStatus;

/**
 * Partial update: null fields stay unchanged.
 *
 * @param version optional optimistic-lock check: the version the client last saw. If someone else
 *                changed the ticket since, the update is rejected with 409 instead of overwriting them.
 */
public record UpdateTicketRequest(
        @Size(max = 200) @Pattern(regexp = ".*\\S.*", message = "must not be blank") String subject,
        @Size(max = 20_000) @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank") String description,
        TicketStatus status,
        TicketPriority priority,
        Long version) {
}
