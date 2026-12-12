package org.example.tenatdesk.tenant;

import jakarta.validation.Valid;
import org.example.tenatdesk.common.web.PageResponse;
import org.example.tenatdesk.tenant.dto.ChangePlanRequest;
import org.example.tenatdesk.tenant.dto.CreateTenantRequest;
import org.example.tenatdesk.tenant.dto.TenantResponse;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.UUID;

/**
 * Platform administration of tenants. Not tenant-scoped (see {@code tenantdesk.tenancy.excluded-paths}).
 * Only the platform admin can call it: {@code /api/admin/**} requires ROLE_PLATFORM_ADMIN (SecurityConfig).
 */
@RestController
@RequestMapping("/api/admin/tenants")
public class TenantAdminController {

    private final TenantService tenantService;

    public TenantAdminController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @PostMapping
    ResponseEntity<TenantResponse> create(@Valid @RequestBody CreateTenantRequest request) {
        Tenant tenant = tenantService.create(request);
        return ResponseEntity.created(URI.create("/api/admin/tenants/" + tenant.getId()))
                .body(TenantResponse.from(tenant));
    }

    @GetMapping("/{id}")
    TenantResponse get(@PathVariable UUID id) {
        return TenantResponse.from(tenantService.get(id));
    }

    @GetMapping
    PageResponse<TenantResponse> list(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return PageResponse.from(tenantService.list(pageable), TenantResponse::from);
    }

    @PostMapping("/{id}/suspend")
    TenantResponse suspend(@PathVariable UUID id) {
        return TenantResponse.from(tenantService.suspend(id));
    }

    @PostMapping("/{id}/activate")
    TenantResponse activate(@PathVariable UUID id) {
        return TenantResponse.from(tenantService.activate(id));
    }

    /** Takes effect on the tenant's next request (the cache entry is evicted, the rate limit follows the plan). */
    @PutMapping("/{id}/plan")
    TenantResponse changePlan(@PathVariable UUID id, @Valid @RequestBody ChangePlanRequest request) {
        return TenantResponse.from(tenantService.changePlan(id, request.plan()));
    }
}
