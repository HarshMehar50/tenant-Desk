package org.example.tenatdesk.user.dto;

import org.example.tenatdesk.user.Role;
import org.example.tenatdesk.user.User;

import java.time.Instant;
import java.util.UUID;

/** Never includes the password hash. */
public record UserResponse(
        UUID id,
        UUID tenantId,
        String email,
        String fullName,
        Role role,
        boolean enabled,
        Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getTenantId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.isEnabled(),
                user.getCreatedAt());
    }
}
