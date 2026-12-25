package org.example.tenatdesk.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.example.tenatdesk.common.error.ApiException;
import org.example.tenatdesk.common.error.ErrorCode;
import org.example.tenatdesk.common.metrics.TenantDeskMetrics;
import org.example.tenatdesk.config.TenantDeskProperties;
import org.example.tenatdesk.tenant.TenantFilter;
import org.example.tenatdesk.ratelimit.RateLimitFilter;
import org.example.tenatdesk.ratelimit.RateLimiter;
import org.example.tenatdesk.tenant.TenantLookup;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Stateless API security.
 * <pre>
 * request ─► RequestIdFilter ─► [security chain: bearer token ─► TenantFilter ─► RateLimitFilter ─► URL rules]
 *         ─► controller (@PreAuthorize)
 * </pre>
 * <ul>
 *   <li>Public: login, signup, health/info, the OpenAPI docs (when enabled).</li>
 *   <li>{@code /actuator/prometheus}: public only when the actuator runs on its own, cluster-internal
 *       port ({@code management.server.port}); otherwise, like the other actuator endpoints, platform admin only.</li>
 *   <li>{@code /api/admin/**}: platform admin only.</li>
 *   <li>Everything else: any valid token; finer role checks are {@code @PreAuthorize} on controllers.</li>
 * </ul>
 * No sessions or cookies, so CSRF protection isn't needed (browsers don't attach bearer tokens automatically).
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {

    private static final String PLATFORM_ADMIN = TokenClaims.PLATFORM_ADMIN_ROLE;

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http,
                                    TenantDeskProperties properties,
                                    TenantLookup tenantLookup,
                                    ObjectProvider<RateLimiter> rateLimiter,
                                    TenantDeskMetrics metrics,
                                    @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver,
                                    Environment environment)
            throws Exception {
        boolean internalManagementPort = isManagementOnSeparatePort(environment);
        AuthenticationEntryPoint unauthorized = (request, response, ex) -> {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            reject(resolver, request, response, ErrorCode.UNAUTHORIZED, "Missing, invalid or expired access token");
        };
        AccessDeniedHandler forbidden = (request, response, ex) ->
                reject(resolver, request, response, ErrorCode.FORBIDDEN, "Access denied");

        http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/platform/login", "/api/signup")
                            .permitAll()
                            .requestMatchers("/actuator/health/**", "/actuator/info", "/livez", "/readyz", "/error")
                            .permitAll()
                            .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll();
                    if (internalManagementPort) {
                        auth.requestMatchers("/actuator/prometheus").permitAll();   // Prometheus scrapes without a token
                    }
                    auth.requestMatchers("/api/admin/**", "/actuator/**").hasRole(PLATFORM_ADMIN)
                            .anyRequest().authenticated();
                })
                .oauth2ResourceServer(oauth -> oauth
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                        .authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden))
                // after the token is verified, before URL authorization
                .addFilterAfter(new TenantFilter(properties.tenancy(), tenantLookup, resolver),
                        BearerTokenAuthenticationFilter.class);
        // absent when tenantdesk.rate-limit.enabled=false
        rateLimiter.ifAvailable(limiter -> http.addFilterAfter(
                new RateLimitFilter(limiter, properties.rateLimit(), resolver, metrics), TenantFilter.class));
        return http.build();
    }

    /** True in Kubernetes, where the chart sets MANAGEMENT_SERVER_PORT=8081 (not exposed by the Service). */
    static boolean isManagementOnSeparatePort(Environment environment) {
        String management = environment.getProperty("management.server.port");
        String server = environment.getProperty("server.port", "8080");
        if (management == null || management.isBlank() || "-1".equals(management)) {
            return false;   // not set (same port as the app) or actuator over HTTP disabled
        }
        return "0".equals(management) || !management.equals(server);   // 0 = random, always its own port
    }

    /** {@code roles: ["ADMIN"]} in the token becomes the authority {@code ROLE_ADMIN}. */
    private static JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName(TokenClaims.ROLES);
        authorities.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    /** BCrypt today; the {@code {bcrypt}} prefix in stored hashes allows switching algorithms later. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /** Security errors use the same problem+json format as every other error. */
    private static void reject(HandlerExceptionResolver resolver, HttpServletRequest request,
                               HttpServletResponse response, ErrorCode code, String detail) {
        resolver.resolveException(request, response, null, new ApiException(code, detail));
    }
}
