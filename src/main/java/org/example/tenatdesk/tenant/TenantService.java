package org.example.tenatdesk.tenant;

import org.example.tenatdesk.common.error.ConflictException;
import org.example.tenatdesk.common.error.ResourceNotFoundException;
import org.example.tenatdesk.tenant.dto.CreateTenantRequest;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class TenantService {

    private final TenantRepository tenants;

    public TenantService(TenantRepository tenants) {
        this.tenants = tenants;
    }

    /** Duplicate slugs are rejected here; a concurrent duplicate still hits the unique constraint (409). */
    @Transactional
    public Tenant create(CreateTenantRequest request) {
        if (tenants.existsBySlug(request.slug())) {
            throw new ConflictException("Slug '%s' is already taken".formatted(request.slug()));
        }
        return tenants.save(new Tenant(request.slug(), request.name().strip()));
    }

    public Tenant get(UUID id) {
        return tenants.findById(id).orElseThrow(() -> new ResourceNotFoundException("Tenant", id));
    }

    public Page<Tenant> list(Pageable pageable) {
        return tenants.findAll(pageable);
    }

    /*
     * Changes below evict the tenant from the Redis cache (TenantLookup). The cache manager is
     * transaction-aware, so the eviction happens only after COMMIT: no request can re-cache the old
     * state in between.
     */

    @Transactional
    @CacheEvict(cacheNames = TenantLookup.CACHE, key = "#id")
    public Tenant suspend(UUID id) {
        Tenant tenant = get(id);
        tenant.suspend();
        return tenant;
    }

    @Transactional
    @CacheEvict(cacheNames = TenantLookup.CACHE, key = "#id")
    public Tenant activate(UUID id) {
        Tenant tenant = get(id);
        tenant.activate();
        return tenant;
    }

    @Transactional
    @CacheEvict(cacheNames = TenantLookup.CACHE, key = "#id")
    public Tenant changePlan(UUID id, TenantPlan plan) {
        Tenant tenant = get(id);
        tenant.changePlan(plan);
        return tenant;
    }
}
