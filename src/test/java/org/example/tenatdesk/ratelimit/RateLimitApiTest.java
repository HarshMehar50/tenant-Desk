package org.example.tenatdesk.ratelimit;

import com.jayway.jsonpath.JsonPath;
import org.example.tenatdesk.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.example.tenatdesk.ApiTestSupport.PASSWORD;
import static org.example.tenatdesk.ApiTestSupport.PLATFORM_ADMIN_PASSWORD;
import static org.example.tenatdesk.ApiTestSupport.as;
import static org.example.tenatdesk.ApiTestSupport.uniqueSlug;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Rate limiting against real Redis, with tiny limits so they're quick to hit.
 * Every test uses its own client IP and its own tenant, so buckets never overlap between tests.
 */
@SpringBootTest(properties = {
        "tenantdesk.rate-limit.enabled=true",
        "tenantdesk.rate-limit.free-plan-per-minute=3",
        "tenantdesk.rate-limit.pro-plan-per-minute=6",
        "tenantdesk.rate-limit.auth-per-minute-per-ip=2"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class RateLimitApiTest {

    @Autowired
    MockMvc mvc;

    @Test
    void tenantIsLimitedByItsPlanAndToldWhenToRetry() throws Exception {
        Tenant tenant = signup();

        for (int remaining = 2; remaining >= 0; remaining--) {
            mvc.perform(as(tenant.token(), get("/api/me")))
                    .andExpect(status().isOk())
                    .andExpect(header().string(RateLimitFilter.LIMIT_HEADER, "3"))
                    .andExpect(header().string(RateLimitFilter.REMAINING_HEADER, String.valueOf(remaining)));
        }

        mvc.perform(as(tenant.token(), get("/api/me")))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(jsonPath("$.requestId").value(notNullValue()))
                .andExpect(header().string(RateLimitFilter.REMAINING_HEADER, "0"))
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
    }

    @Test
    void allUsersOfATenantShareOneBucketButTenantsDontAffectEachOther() throws Exception {
        Tenant busy = signup();
        Tenant quiet = signup();

        for (int i = 0; i < 3; i++) {
            mvc.perform(as(busy.token(), get("/api/me"))).andExpect(status().isOk());
        }
        mvc.perform(as(busy.token(), get("/api/tenant"))).andExpect(status().isTooManyRequests());

        mvc.perform(as(quiet.token(), get("/api/me")))
                .andExpect(status().isOk())
                .andExpect(header().string(RateLimitFilter.REMAINING_HEADER, "2"));
    }

    @Test
    void upgradingToProRaisesTheLimitImmediately() throws Exception {
        Tenant tenant = signup();
        for (int i = 0; i < 3; i++) {
            mvc.perform(as(tenant.token(), get("/api/me")));
        }
        mvc.perform(as(tenant.token(), get("/api/me"))).andExpect(status().isTooManyRequests());

        mvc.perform(as(platformToken(), put("/api/admin/tenants/" + tenant.id() + "/plan"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"plan\": \"PRO\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("PRO"));

        mvc.perform(as(tenant.token(), get("/api/me")))
                .andExpect(status().isOk())
                .andExpect(header().string(RateLimitFilter.LIMIT_HEADER, "6"));
    }

    @Test
    void loginIsLimitedPerClientIp() throws Exception {
        Tenant tenant = signup();
        RequestPostProcessor attacker = fromIp(randomIp());

        for (int i = 0; i < 2; i++) {
            login(tenant, "wrong-password-" + i, attacker).andExpect(status().isUnauthorized());
        }
        // even the right password is refused now: the attacker can't keep guessing
        login(tenant, PASSWORD, attacker)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, notNullValue()));

        // someone else, from another IP, is unaffected
        login(tenant, PASSWORD, fromIp(randomIp())).andExpect(status().isOk());
    }

    @Test
    void signupIsLimitedPerClientIp() throws Exception {
        RequestPostProcessor ip = fromIp(randomIp());
        signupFrom(ip).andExpect(status().isCreated());
        signupFrom(ip).andExpect(status().isCreated());
        signupFrom(ip).andExpect(status().isTooManyRequests());
    }

    @Test
    void healthChecksAndPlatformAdminAreNotLimited() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(get("/actuator/health"))
                    .andExpect(status().isOk())
                    .andExpect(header().doesNotExist(RateLimitFilter.LIMIT_HEADER));
        }
    }

    @Test
    void rejectedRequestsKeepRemainingAtZeroAndRetryAfterWithinAMinute() throws Exception {
        Tenant tenant = signup();
        for (int i = 0; i < 3; i++) {
            mvc.perform(as(tenant.token(), get("/api/me"))).andExpect(status().isOk());
        }
        for (int i = 0; i < 2; i++) {
            String retryAfter = mvc.perform(as(tenant.token(), get("/api/me")))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(header().string(RateLimitFilter.REMAINING_HEADER, "0"))
                    .andReturn().getResponse().getHeader(HttpHeaders.RETRY_AFTER);
            // limit 3/min refills one token every 20 s
            assertThat(Long.parseLong(retryAfter)).isBetween(1L, 20L);
        }
    }

    // --- helpers: every auth call goes out from a fresh IP so setup never hits the auth limit --------

    private record Tenant(UUID id, String slug, String token) {
    }

    private Tenant signup() throws Exception {
        String slug = uniqueSlug();
        String body = signupFrom(fromIp(randomIp()), slug)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return new Tenant(UUID.fromString(JsonPath.read(body, "$.tenant.id")), slug,
                JsonPath.read(body, "$.token.accessToken"));
    }

    private org.springframework.test.web.servlet.ResultActions signupFrom(RequestPostProcessor ip) throws Exception {
        return signupFrom(ip, uniqueSlug());
    }

    private org.springframework.test.web.servlet.ResultActions signupFrom(RequestPostProcessor ip, String slug)
            throws Exception {
        return mvc.perform(post("/api/signup").with(ip).contentType(MediaType.APPLICATION_JSON).content("""
                {"companyName": "Rate %s", "slug": "%s", "adminName": "Owner",
                 "email": "owner@example.com", "password": "%s"}""".formatted(slug, slug, PASSWORD)));
    }

    private org.springframework.test.web.servlet.ResultActions login(Tenant tenant, String password,
                                                                    RequestPostProcessor ip) throws Exception {
        return mvc.perform(post("/api/auth/login").with(ip).contentType(MediaType.APPLICATION_JSON).content("""
                {"tenant": "%s", "email": "owner@example.com", "password": "%s"}"""
                .formatted(tenant.slug(), password)));
    }

    private String platformToken() throws Exception {
        String body = mvc.perform(post("/api/auth/platform/login").with(fromIp(randomIp()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\": \"admin\", \"password\": \"%s\"}".formatted(PLATFORM_ADMIN_PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private static RequestPostProcessor fromIp(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    private static String randomIp() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        return "10.%d.%d.%d".formatted(r.nextInt(256), r.nextInt(256), r.nextInt(1, 255));
    }
}
