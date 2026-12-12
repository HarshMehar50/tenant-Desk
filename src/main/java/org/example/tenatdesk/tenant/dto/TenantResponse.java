package org.example.tenatdesk.tenant.dto;

import org.example.tenatdesk.tenant.Tenant;
import org.example.tenatdesk.tenant.TenantPlan;
import org.example.tenatdesk.tenant.TenantStatus;

import java.time.Instant;
import java.util.UUID;

public record TenantResponse(
        UUID id,
        String slug,
        String name,
        TenantStatus status,
        TenantPlan plan,
        Instant createdAt,
        Instant updatedAt) {

    public static TenantResponse from(Tenant tenant) {
        return new TenantResponse(
                tenant.getId(),
                tenant.getSlug(),
                tenant.getName(),
                tenant.getStatus(),
                tenant.getPlan(),
                tenant.getCreatedAt(),
                tenant.getUpdatedAt());
    }
}
