package org.example.tenatdesk.tenant;

import java.util.UUID;

/**
 * The few tenant facts needed on every request, in a form that can be cached in Redis
 * (a plain record serialized as JSON, never the JPA entity).
 */
public record TenantSnapshot(UUID id, String slug, TenantStatus status, TenantPlan plan) {

    static TenantSnapshot from(Tenant tenant) {
        return new TenantSnapshot(tenant.getId(), tenant.getSlug(), tenant.getStatus(), tenant.getPlan());
    }

    public boolean isActive() {
        return status == TenantStatus.ACTIVE;
    }
}
