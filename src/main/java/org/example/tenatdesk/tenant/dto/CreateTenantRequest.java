package org.example.tenatdesk.tenant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateTenantRequest(
        @NotBlank @Size(max = 200) String name,
        @NotBlank
        @Pattern(regexp = SLUG_PATTERN,
                message = "must be 3-63 lowercase letters, digits or hyphens, and not start or end with a hyphen")
        String slug) {

    /** Same rule as the ck_tenants_slug constraint in V1__create_tenants.sql. */
    public static final String SLUG_PATTERN = "^[a-z0-9]([a-z0-9-]{1,61}[a-z0-9])$";
}
