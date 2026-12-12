package org.example.tenatdesk.tenant;

import org.example.tenatdesk.ApiTestSupport.SignedUpTenant;
import org.example.tenatdesk.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.example.tenatdesk.ApiTestSupport.as;
import static org.example.tenatdesk.ApiTestSupport.platformAdminToken;
import static org.example.tenatdesk.ApiTestSupport.signup;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The tenant lookup on every request is cached in Redis and evicted when the tenant changes. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class TenantCacheTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    StringRedisTemplate redis;

    @Test
    void firstRequestCachesTenantAsJsonUnderTenantKey() throws Exception {
        SignedUpTenant tenant = signup(mvc);
        String key = cacheKey(tenant);

        mvc.perform(as(tenant.adminToken(), get("/api/me"))).andExpect(status().isOk());

        assertThat(redis.hasKey(key)).isTrue();
        assertThat(redis.opsForValue().get(key))
                .contains("\"slug\":\"" + tenant.slug() + "\"")
                .contains("\"status\":\"ACTIVE\"")
                .contains("\"plan\":\"FREE\"");
        assertThat(redis.getExpire(key)).isPositive();   // has a TTL
    }

    @Test
    void suspendingEvictsSoEveryPodSeesItOnTheNextRequest() throws Exception {
        SignedUpTenant tenant = signup(mvc);
        mvc.perform(as(tenant.adminToken(), get("/api/me"))).andExpect(status().isOk());
        assertThat(redis.hasKey(cacheKey(tenant))).isTrue();

        mvc.perform(as(platformAdminToken(mvc), post("/api/admin/tenants/" + tenant.tenantId() + "/suspend")))
                .andExpect(status().isOk());

        assertThat(redis.hasKey(cacheKey(tenant))).isFalse();
        mvc.perform(as(tenant.adminToken(), get("/api/me"))).andExpect(status().isForbidden());
    }

    @Test
    void planChangeEvicts() throws Exception {
        SignedUpTenant tenant = signup(mvc);
        mvc.perform(as(tenant.adminToken(), get("/api/me")));

        mvc.perform(as(platformAdminToken(mvc), put("/api/admin/tenants/" + tenant.tenantId() + "/plan"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"plan\": \"PRO\"}"))
                .andExpect(status().isOk());
        mvc.perform(as(tenant.adminToken(), get("/api/me")));

        assertThat(redis.opsForValue().get(cacheKey(tenant))).contains("\"plan\":\"PRO\"");
    }

    private static String cacheKey(SignedUpTenant tenant) {
        return "tenantdesk:cache:" + TenantLookup.CACHE + "::" + tenant.tenantId();
    }
}
