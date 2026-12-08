package org.example.tenatdesk.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * {@code tenantdesk.auth.*}. There is deliberately no default JWT secret: the app refuses to start
 * without one, so a production deploy can't silently run with a dev key.
 */
@Validated
@ConfigurationProperties("tenantdesk.auth")
public record AuthProperties(
        @Valid @NotNull Jwt jwt,
        @Valid @DefaultValue PlatformAdmin platformAdmin) {

    /**
     * @param secret         HMAC-SHA256 signing key, at least 32 characters (256 bits)
     * @param issuer         {@code iss} claim written into and required on every token
     * @param accessTokenTtl how long an access token is valid
     */
    public record Jwt(
            @NotBlank @Size(min = 32) String secret,
            @NotBlank @DefaultValue("tenantdesk") String issuer,
            @NotNull @DefaultValue("15m") Duration accessTokenTtl) {
    }

    /**
     * The operator account for {@code /api/admin/**}. It isn't a tenant user and isn't stored in the database.
     * Leave both empty to disable platform login entirely.
     *
     * @param passwordHash in Spring Security's {@code {id}hash} format, e.g. {@code {bcrypt}$2a$10$...}
     */
    public record PlatformAdmin(String username, String passwordHash) {

        public boolean isConfigured() {
            return StringUtils.hasText(username) && StringUtils.hasText(passwordHash);
        }
    }
}
