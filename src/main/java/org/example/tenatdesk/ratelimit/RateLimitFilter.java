package org.example.tenatdesk.ratelimit;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.example.tenatdesk.common.error.ApiException;
import org.example.tenatdesk.common.error.ErrorCode;
import org.example.tenatdesk.common.metrics.TenantDeskMetrics;
import org.example.tenatdesk.config.TenantDeskProperties;
import org.example.tenatdesk.tenant.TenantFilter;
import org.example.tenatdesk.tenant.TenantSnapshot;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.io.IOException;
import java.util.Set;

/**
 * Applies the limits. Runs in the security chain right after {@link TenantFilter} (see SecurityConfig):
 * <ul>
 *   <li>Login and signup: per client IP, {@code auth-per-minute-per-ip}. Slows down password guessing
 *       and mass signups. Behind the ALB the client IP comes from X-Forwarded-For
 *       ({@code server.forward-headers-strategy}).</li>
 *   <li>Tenant requests: per tenant (all its users share one bucket), sized by the tenant's plan.</li>
 *   <li>Everything else (health checks, platform admin): not limited.</li>
 * </ul>
 * Every limited response carries {@code X-RateLimit-Limit} and {@code X-RateLimit-Remaining}; a rejected
 * one gets {@code 429 RATE_LIMITED} and {@code Retry-After} (seconds).
 */
public class RateLimitFilter extends OncePerRequestFilter {

    public static final String LIMIT_HEADER = "X-RateLimit-Limit";
    public static final String REMAINING_HEADER = "X-RateLimit-Remaining";
    static final Set<String> AUTH_PATHS = Set.of("/api/auth/login", "/api/auth/platform/login", "/api/signup");

    private final RateLimiter limiter;
    private final TenantDeskProperties.RateLimit limits;
    private final HandlerExceptionResolver exceptionResolver;
    private final TenantDeskMetrics metrics;

    public RateLimitFilter(RateLimiter limiter, TenantDeskProperties.RateLimit limits,
                           HandlerExceptionResolver exceptionResolver, TenantDeskMetrics metrics) {
        this.metrics = metrics;
        this.limiter = limiter;
        this.limits = limits;
        this.exceptionResolver = exceptionResolver;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Target target = target(request);
        if (target == null) {
            chain.doFilter(request, response);
            return;
        }

        RateLimiter.Decision decision = limiter.tryConsume(target.key(), target.perMinute());
        if (decision.applied()) {
            response.setHeader(LIMIT_HEADER, String.valueOf(decision.limit()));
            response.setHeader(REMAINING_HEADER, String.valueOf(decision.remaining()));
        }
        if (!decision.allowed()) {
            metrics.rateLimited(target.scope(), target.plan());
            response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(decision.retryAfterSeconds()));
            exceptionResolver.resolveException(request, response, null, new ApiException(ErrorCode.RATE_LIMITED,
                    "Too many requests; retry in %d seconds".formatted(decision.retryAfterSeconds())));
            return;
        }
        chain.doFilter(request, response);
    }

    private Target target(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (HttpMethod.POST.matches(request.getMethod()) && AUTH_PATHS.contains(path)) {
            return new Target("auth-ip:" + request.getRemoteAddr(), limits.authPerMinutePerIp(), "auth", "none");
        }
        if (request.getAttribute(TenantFilter.TENANT_ATTRIBUTE) instanceof TenantSnapshot tenant) {
            return new Target("tenant:" + tenant.id(), limits.perMinute(tenant.plan()), "tenant", tenant.plan().name());
        }
        return null;
    }

    private record Target(String key, int perMinute, String scope, String plan) {
    }
}
