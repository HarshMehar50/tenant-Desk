package org.example.tenatdesk.tenant;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.example.tenatdesk.common.error.ApiException;
import org.example.tenatdesk.common.error.ErrorCode;
import org.example.tenatdesk.config.TenantDeskProperties;
import org.example.tenatdesk.security.TokenClaims;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.PathMatcher;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.io.IOException;
import java.util.UUID;

/**
 * Sets {@link TenantContext} from the verified access token's {@code tenant_id} claim.
 * <p>
 * The tenant comes only from the signed token, never from something the client can freely choose.
 * The optional {@code X-Tenant-Id} header is accepted as a safety check: if sent, it must match the token.
 * <p>
 * Runs inside the Spring Security chain, right after the bearer token is verified (see SecurityConfig).
 * It's deliberately not a {@code @Component}, so Spring Boot doesn't also register it as a plain servlet filter.
 * <ul>
 *   <li>No authentication: passes through; the URL rules then answer 401.</li>
 *   <li>Token without a tenant (platform admin) on a tenant endpoint: 403.</li>
 *   <li>Header differs from token: 403 TENANT_MISMATCH.</li>
 *   <li>Tenant deleted or suspended: 404 / 403, effective immediately even for unexpired tokens.</li>
 * </ul>
 * The tenant is read through {@link TenantLookup} (cached in Redis) and stored in the request attribute
 * {@link #TENANT_ATTRIBUTE} for later filters, e.g. the rate limiter needs the plan.
 */
public class TenantFilter extends OncePerRequestFilter {

    public static final String MDC_KEY = "tenantId";
    public static final String TENANT_ATTRIBUTE = TenantFilter.class.getName() + ".tenant";

    private final TenantDeskProperties.Tenancy settings;
    private final TenantLookup tenants;
    private final HandlerExceptionResolver exceptionResolver;
    private final PathMatcher pathMatcher = new AntPathMatcher();

    public TenantFilter(TenantDeskProperties.Tenancy settings,
                        TenantLookup tenants,
                        HandlerExceptionResolver exceptionResolver) {
        this.settings = settings;
        this.tenants = tenants;
        this.exceptionResolver = exceptionResolver;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return settings.excludedPaths().stream().anyMatch(pattern -> pathMatcher.match(pattern, path));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwtAuthentication)) {
            chain.doFilter(request, response);
            return;
        }

        TenantSnapshot tenant;
        try {
            tenant = resolve(jwtAuthentication.getToken(), request.getHeader(settings.headerName()));
        } catch (ApiException ex) {
            exceptionResolver.resolveException(request, response, null, ex);
            return;
        }

        request.setAttribute(TENANT_ATTRIBUTE, tenant);
        TenantContext.set(tenant.id());
        MDC.put(MDC_KEY, tenant.id().toString());
        try {
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
            MDC.remove(MDC_KEY);
        }
    }

    private TenantSnapshot resolve(Jwt token, String headerValue) {
        String claim = token.getClaimAsString(TokenClaims.TENANT_ID);
        if (claim == null) {
            throw new ApiException(ErrorCode.FORBIDDEN, "This token is not bound to a tenant");
        }
        UUID tenantId = UUID.fromString(claim);   // we signed it, so it's well-formed

        if (StringUtils.hasText(headerValue) && !headerValue.strip().equalsIgnoreCase(claim)) {
            throw new ApiException(ErrorCode.TENANT_MISMATCH,
                    "%s does not match the signed-in tenant".formatted(settings.headerName()));
        }

        TenantSnapshot tenant = tenants.find(tenantId);
        if (tenant == null) {
            throw new ApiException(ErrorCode.TENANT_NOT_FOUND, "Unknown tenant");
        }
        if (!tenant.isActive()) {
            throw new ApiException(ErrorCode.TENANT_SUSPENDED, "Tenant is suspended");
        }
        return tenant;
    }
}
