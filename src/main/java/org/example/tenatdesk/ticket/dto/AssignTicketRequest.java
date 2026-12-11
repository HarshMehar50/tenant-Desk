package org.example.tenatdesk.ticket.dto;

import java.util.UUID;

/** @param assigneeId an enabled ADMIN or AGENT of the same company; null unassigns. */
public record AssignTicketRequest(UUID assigneeId) {
}
