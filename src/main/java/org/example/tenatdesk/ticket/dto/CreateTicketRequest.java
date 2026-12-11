package org.example.tenatdesk.ticket.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.example.tenatdesk.ticket.TicketPriority;

import java.util.UUID;

/**
 * @param priority    defaults to NORMAL
 * @param requesterId staff only: open the ticket on behalf of a customer. Defaults to the caller.
 */
public record CreateTicketRequest(
        @NotBlank @Size(max = 200) String subject,
        @NotBlank @Size(max = 20_000) String description,
        TicketPriority priority,
        UUID requesterId) {
}
