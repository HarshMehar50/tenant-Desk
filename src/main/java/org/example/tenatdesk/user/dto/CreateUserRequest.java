package org.example.tenatdesk.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.example.tenatdesk.user.Role;

/**
 * An admin adds a user with an initial password.
 * TODO: replace with an email invitation once email sending exists.
 */
public record CreateUserRequest(
        @NotBlank @Size(max = 200) String fullName,
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(min = 12, max = 64) String password,
        @NotNull Role role) {
}
