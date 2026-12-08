package org.example.tenatdesk.tenant;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import org.example.tenatdesk.common.persistence.BaseEntity;

import java.util.UUID;

/**
 * Base class for every entity that belongs to a tenant (tickets, users, ...).
 * {@code tenant_id} is filled from {@link TenantContext} on insert and can never be changed.
 * <p>
 * This is a convenience, not the security boundary: Postgres row-level security enforces isolation
 * even if application code gets this wrong. The table must call {@code enable_tenant_isolation(...)}
 * in its migration.
 */
@MappedSuperclass
public abstract class TenantScopedEntity extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    public UUID getTenantId() {
        return tenantId;
    }

    @PrePersist
    protected void assignTenant() {
        if (tenantId == null) {
            tenantId = TenantContext.require();
        }
    }
}
