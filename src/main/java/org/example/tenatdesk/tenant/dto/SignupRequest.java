package org.example.tenatdesk.tenant.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** A company signs up: creates the tenant and its first admin in one step. */
public record SignupRequest(
        @NotBlank @Size(max = 200) String companyName,
        @NotBlank
        @Pattern(regexp = CreateTenantRequest.SLUG_PATTERN,
                message = "must be 3-63 lowercase letters, digits or hyphens, and not start or end with a hyphen")
        String slug,
        @NotBlank @Size(max = 200) String adminName,
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(min = 12, max = 64) String password) {
}
