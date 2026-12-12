package org.example.tenatdesk.tenant;

import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Tenant lookup for every authenticated request ({@link TenantFilter}), cached in Redis so the
 * database isn't hit on each call. Redis is shared by all pods, so when {@link TenantService} evicts
 * an entry (suspend, activate, plan change), every pod sees the change on its next request.
 */
@Service
public class TenantLookup {

    public static final String CACHE = "tenants";

    private final TenantRepository tenants;

    public TenantLookup(TenantRepository tenants) {
        this.tenants = tenants;
    }

    /** Unknown ids aren't cached, so a tenant created a moment later is found straight away. */
    @Cacheable(cacheNames = CACHE, key = "#tenantId", unless = "#result == null")
    public TenantSnapshot find(UUID tenantId) {
        return tenants.findById(tenantId).map(TenantSnapshot::from).orElse(null);
    }
}
