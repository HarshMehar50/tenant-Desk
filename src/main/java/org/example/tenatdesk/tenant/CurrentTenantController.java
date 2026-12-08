package org.example.tenatdesk.tenant;

import org.example.tenatdesk.tenant.dto.TenantResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Tenant-scoped: returns the tenant the request was resolved to. */
@RestController
public class CurrentTenantController {

    private final TenantService tenantService;

    public CurrentTenantController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @GetMapping("/api/tenant")
    TenantResponse current() {
        return TenantResponse.from(tenantService.get(TenantContext.require()));
    }
}
