package org.example.tenatdesk.user.dto;

import org.example.tenatdesk.user.User;

import java.util.UUID;

/** A user as shown inside other resources (ticket requester, assignee, comment author). */
public record UserSummary(UUID id, String fullName, String email) {

    public static UserSummary from(User user) {
        return user == null ? null : new UserSummary(user.getId(), user.getFullName(), user.getEmail());
    }
}
