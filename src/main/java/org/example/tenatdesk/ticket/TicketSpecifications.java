package org.example.tenatdesk.ticket;

import org.example.tenatdesk.common.error.ApiException;
import org.example.tenatdesk.common.error.ErrorCode;
import org.example.tenatdesk.user.Role;
import org.example.tenatdesk.user.User;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.UUID;

/**
 * Builds the WHERE clause for ticket lists. There's no tenant condition here: row-level security adds it.
 * There IS a requester condition for customers, because inside one company a customer may only see
 * their own tickets.
 */
final class TicketSpecifications {

    private TicketSpecifications() {
    }

    static Specification<Ticket> visibleTo(User viewer, TicketFilter filter) {
        Specification<Ticket> spec = (root, query, cb) -> cb.conjunction();

        if (viewer.getRole() == Role.CUSTOMER) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("requester").get("id"), viewer.getId()));
        }
        if (filter.status() != null && !filter.status().isEmpty()) {
            spec = spec.and((root, query, cb) -> root.get("status").in(filter.status()));
        }
        if (filter.priority() != null && !filter.priority().isEmpty()) {
            spec = spec.and((root, query, cb) -> root.get("priority").in(filter.priority()));
        }
        if (StringUtils.hasText(filter.assignee())) {
            spec = spec.and(assignee(filter.assignee().strip(), viewer));
        }
        if (filter.requesterId() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("requester").get("id"), filter.requesterId()));
        }
        if (StringUtils.hasText(filter.q())) {
            String pattern = "%" + escapeLike(filter.q().strip().toLowerCase(Locale.ROOT)) + "%";
            spec = spec.and((root, query, cb) -> cb.like(cb.lower(root.get("subject")), pattern, '\\'));
        }
        return spec;
    }

    private static Specification<Ticket> assignee(String value, User viewer) {
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "me" -> (root, query, cb) -> cb.equal(root.get("assignee").get("id"), viewer.getId());
            case "none" -> (root, query, cb) -> cb.isNull(root.get("assignee"));
            default -> {
                UUID id = parseUuid(value);
                yield (root, query, cb) -> cb.equal(root.get("assignee").get("id"), id);
            }
        };
    }

    private static UUID parseUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ex) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "assignee must be 'me', 'none' or a user id");
        }
    }

    /** Treat % and _ typed by the user as literal characters, not wildcards. */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
