package org.example.tenatdesk.ticket;

import java.util.List;
import java.util.UUID;

/**
 * Query parameters of {@code GET /api/tickets}. Every field is optional; values within a list are OR-ed,
 * different fields are AND-ed.
 *
 * @param status      e.g. {@code ?status=OPEN&status=PENDING}
 * @param priority    e.g. {@code ?priority=HIGH&priority=URGENT}
 * @param assignee    {@code me}, {@code none} (unassigned) or a user id
 * @param requesterId tickets raised by one user
 * @param q           case-insensitive text search in the subject
 */
public record TicketFilter(
        List<TicketStatus> status,
        List<TicketPriority> priority,
        String assignee,
        UUID requesterId,
        String q) {
}
