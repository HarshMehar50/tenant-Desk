package org.example.tenatdesk.security.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * @param tenant the company's slug, e.g. "acme" (the same email can exist in several companies)
 */
public record LoginRequest(
        @NotBlank @Size(max = 63) String tenant,
        @NotBlank @Size(max = 254) String email,
        @NotBlank @Size(max = 128) String password) {
}
