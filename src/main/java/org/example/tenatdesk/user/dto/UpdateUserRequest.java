package org.example.tenatdesk.user.dto;

import org.example.tenatdesk.user.Role;

/** Partial update: null fields are left unchanged. */
public record UpdateUserRequest(Role role, Boolean enabled) {
}
