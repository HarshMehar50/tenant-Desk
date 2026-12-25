package org.example.tenatdesk.security;

import org.example.tenatdesk.common.error.ApiException;
import org.example.tenatdesk.common.error.ErrorCode;
import org.example.tenatdesk.common.metrics.TenantDeskMetrics;
import org.example.tenatdesk.config.AuthProperties;
import org.example.tenatdesk.security.dto.LoginRequest;
import org.example.tenatdesk.security.dto.PlatformLoginRequest;
import org.example.tenatdesk.tenant.Tenant;
import org.example.tenatdesk.tenant.TenantContext;
import org.example.tenatdesk.tenant.TenantRepository;
import org.example.tenatdesk.user.Passwords;
import org.example.tenatdesk.user.User;
import org.example.tenatdesk.user.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Checks credentials and issues tokens.
 * <p>
 * Every failure (unknown company, unknown email, wrong password, disabled user) returns the same
 * {@code INVALID_CREDENTIALS} error, and a password hash is always checked, so neither the message
 * nor the response time reveals which accounts exist.
 */
@Service
public class AuthService {

    private final TenantRepository tenants;
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final AuthProperties.PlatformAdmin platformAdmin;
    private final TenantDeskMetrics metrics;
    /** Compared against when there is no real hash, to keep timing the same. */
    private final String dummyHash;

    public AuthService(TenantRepository tenants, UserRepository users, PasswordEncoder passwordEncoder,
                       TokenService tokenService, AuthProperties properties, TenantDeskMetrics metrics) {
        this.metrics = metrics;
        this.tenants = tenants;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.platformAdmin = properties.platformAdmin();
        this.dummyHash = passwordEncoder.encode("timing-equalizer-not-a-real-password");
    }

    public TokenResponse login(LoginRequest request) {
        return counted("user", () -> authenticate(request));
    }

    public TokenResponse platformLogin(PlatformLoginRequest request) {
        return counted("platform", () -> authenticatePlatformAdmin(request));
    }

    private TokenResponse counted(String type, Supplier<TokenResponse> attempt) {
        try {
            TokenResponse token = attempt.get();
            metrics.login(type, true);
            return token;
        } catch (ApiException ex) {
            metrics.login(type, false);
            throw ex;
        }
    }

    private TokenResponse authenticate(LoginRequest request) {
        Optional<Tenant> tenant = tenants.findBySlug(request.tenant().strip().toLowerCase(Locale.ROOT));
        if (tenant.isEmpty()) {
            passwordEncoder.matches(request.password(), dummyHash);
            throw invalidCredentials();
        }
        if (!tenant.get().isActive()) {
            throw new ApiException(ErrorCode.TENANT_SUSPENDED, "Tenant is suspended");
        }

        // users is tenant-scoped: the lookup must run inside the tenant, or RLS hides every row
        Optional<User> user = TenantContext.callAs(tenant.get().getId(),
                () -> users.findByEmail(Passwords.normalizeEmail(request.email())));

        boolean passwordMatches = passwordEncoder.matches(
                request.password(), user.map(User::getPasswordHash).orElse(dummyHash));
        if (user.isEmpty() || !passwordMatches || !user.get().isEnabled()) {
            throw invalidCredentials();
        }
        return tokenService.issueForUser(user.get());
    }

    private TokenResponse authenticatePlatformAdmin(PlatformLoginRequest request) {
        if (!platformAdmin.isConfigured()) {
            passwordEncoder.matches(request.password(), dummyHash);
            throw invalidCredentials();
        }
        boolean usernameMatches = MessageDigest.isEqual(
                request.username().getBytes(StandardCharsets.UTF_8),
                platformAdmin.username().getBytes(StandardCharsets.UTF_8));
        boolean passwordMatches = passwordEncoder.matches(request.password(), platformAdmin.passwordHash());
        if (!usernameMatches || !passwordMatches) {
            throw invalidCredentials();
        }
        return tokenService.issueForPlatformAdmin(platformAdmin.username());
    }

    private static ApiException invalidCredentials() {
        return new ApiException(ErrorCode.INVALID_CREDENTIALS, "Invalid credentials");
    }
}
