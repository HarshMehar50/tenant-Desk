package org.example.tenatdesk.tenant;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.example.tenatdesk.common.error.ApiException;
import org.example.tenatdesk.common.error.ErrorCode;
import org.example.tenatdesk.config.TenantDeskProperties;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.PathMatcher;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.io.IOException;
import java.util.UUID;

/**
 * Resolves the tenant for every request (except {@code tenantdesk.tenancy.excluded-paths}) and puts it in
 * {@link TenantContext} and the logging context.
 * <p>
 * Today the tenant comes from the {@code X-Tenant-Id} header. In phase 3 it will come from the
 * authenticated user's token instead, and this filter will move after the security filters.
 * <p>
 * Errors are passed to the {@link HandlerExceptionResolver}, so they get the same JSON format as
 * errors thrown from controllers.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)   // right after RequestIdFilter
public class TenantFilter extends OncePerRequestFilter {

    public static final String MDC_KEY = "tenantId";

    private final TenantDeskProperties.Tenancy settings;
    private final TenantRepository tenants;
    private final HandlerExceptionResolver exceptionResolver;
    private final PathMatcher pathMatcher = new AntPathMatcher();

    public TenantFilter(TenantDeskProperties properties,
                        TenantRepository tenants,
                        @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
        this.settings = properties.tenancy();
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
        Tenant tenant;
        try {
            tenant = resolve(request.getHeader(settings.headerName()));
        } catch (ApiException ex) {
            exceptionResolver.resolveException(request, response, null, ex);
            return;
        }

        TenantContext.set(tenant.getId());
        MDC.put(MDC_KEY, tenant.getId().toString());
        try {
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
            MDC.remove(MDC_KEY);
        }
    }

    private Tenant resolve(String headerValue) {
        if (!StringUtils.hasText(headerValue)) {
            throw new ApiException(ErrorCode.TENANT_REQUIRED, "Missing %s header".formatted(settings.headerName()));
        }
        UUID tenantId;
        try {
            tenantId = UUID.fromString(headerValue.strip());
        } catch (IllegalArgumentException ex) {
            throw new ApiException(ErrorCode.TENANT_REQUIRED, "%s must be a UUID".formatted(settings.headerName()));
        }
        Tenant tenant = tenants.findById(tenantId)
                .orElseThrow(() -> new ApiException(ErrorCode.TENANT_NOT_FOUND, "Unknown tenant"));
        if (!tenant.isActive()) {
            throw new ApiException(ErrorCode.TENANT_SUSPENDED, "Tenant is suspended");
        }
        return tenant;
    }
}
