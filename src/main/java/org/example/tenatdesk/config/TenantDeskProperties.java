package org.example.tenatdesk.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * Typed binding for the {@code tenantdesk.*} properties. The app fails at startup if a value is invalid.
 */
@Validated
@ConfigurationProperties("tenantdesk")
public record TenantDeskProperties(
        @Valid @DefaultValue Tenancy tenancy,
        @Valid @DefaultValue RateLimit rateLimit) {

    /**
     * @param headerName    optional request header; if sent, it must match the tenant in the access token
     * @param excludedPaths Ant-style path patterns that don't need a tenant (admin API, login, signup, health)
     */
    public record Tenancy(
            @NotBlank @DefaultValue("X-Tenant-Id") String headerName,
            @NotNull @DefaultValue({"/actuator/**", "/api/admin/**", "/api/auth/**", "/api/signup", "/error"})
            List<String> excludedPaths) {
    }

    public record RateLimit(
            @DefaultValue("true") boolean enabled,
            @Positive @DefaultValue("120") int defaultRequestsPerMinute) {
    }
}
