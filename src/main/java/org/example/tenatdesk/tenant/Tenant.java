package org.example.tenatdesk.tenant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import org.example.tenatdesk.common.persistence.BaseEntity;

/**
 * A customer company. Platform-level: the tenants table itself is not tenant-scoped.
 */
@Entity
@Table(name = "tenants")
public class Tenant extends BaseEntity {

    /** DNS-label-safe, so it can later become a subdomain: {@code acme.example.com}. Immutable. */
    @Column(nullable = false, updatable = false, length = 63)
    private String slug;

    @Column(nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TenantStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TenantPlan plan;

    protected Tenant() {
    }

    public Tenant(String slug, String name) {
        this.slug = slug;
        this.name = name;
        this.status = TenantStatus.ACTIVE;
        this.plan = TenantPlan.FREE;
    }

    public TenantPlan getPlan() {
        return plan;
    }

    public void changePlan(TenantPlan plan) {
        this.plan = plan;
    }

    public String getSlug() {
        return slug;
    }

    public String getName() {
        return name;
    }

    public TenantStatus getStatus() {
        return status;
    }

    public boolean isActive() {
        return status == TenantStatus.ACTIVE;
    }

    public void suspend() {
        status = TenantStatus.SUSPENDED;
    }

    public void activate() {
        status = TenantStatus.ACTIVE;
    }
}
