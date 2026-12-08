package org.example.tenatdesk.tenant;

import org.example.tenatdesk.security.TokenService;
import org.example.tenatdesk.tenant.dto.CreateTenantRequest;
import org.example.tenatdesk.tenant.dto.SignupRequest;
import org.example.tenatdesk.tenant.dto.SignupResponse;
import org.example.tenatdesk.tenant.dto.TenantResponse;
import org.example.tenatdesk.user.Role;
import org.example.tenatdesk.user.User;
import org.example.tenatdesk.user.UserService;
import org.example.tenatdesk.user.dto.CreateUserRequest;
import org.example.tenatdesk.user.dto.UserResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SignupService {

    private final TenantService tenantService;
    private final UserService userService;
    private final TenantTransactionBinder transactionBinder;
    private final TokenService tokenService;

    public SignupService(TenantService tenantService, UserService userService,
                         TenantTransactionBinder transactionBinder, TokenService tokenService) {
        this.tenantService = tenantService;
        this.userService = userService;
        this.transactionBinder = transactionBinder;
        this.tokenService = tokenService;
    }

    /**
     * One transaction: if creating the admin fails, the tenant isn't created either.
     * A taken slug gives 409 CONFLICT.
     */
    @Transactional
    public SignupResponse signup(SignupRequest request) {
        Tenant tenant = tenantService.create(new CreateTenantRequest(request.companyName(), request.slug()));

        // The transaction started without a tenant; point it (and TenantContext) at the new one
        // so the RLS policy on users accepts the insert.
        transactionBinder.bindCurrentTransaction(tenant.getId());
        User admin = TenantContext.callAs(tenant.getId(), () -> userService.create(
                new CreateUserRequest(request.adminName(), request.email(), request.password(), Role.ADMIN)));

        return new SignupResponse(
                TenantResponse.from(tenant),
                UserResponse.from(admin),
                tokenService.issueForUser(admin));
    }
}
