package org.example.tenatdesk.tenant;

import org.example.tenatdesk.ApiTestSupport.SignedUpTenant;
import org.example.tenatdesk.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.example.tenatdesk.ApiTestSupport.as;
import static org.example.tenatdesk.ApiTestSupport.platformAdminToken;
import static org.example.tenatdesk.ApiTestSupport.signup;
import static org.example.tenatdesk.ApiTestSupport.uniqueSlug;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Tenant admin API and tenant resolution, end-to-end through HTTP, security and Postgres. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class TenantApiTest {

    @Autowired
    MockMvc mvc;

    String platformToken;

    @BeforeEach
    void signInAsPlatformAdmin() throws Exception {
        platformToken = platformAdminToken(mvc);
    }

    @Test
    void createGetAndListTenant() throws Exception {
        String slug = uniqueSlug();
        String id = createTenant(slug);

        mvc.perform(as(platformToken, get("/api/admin/tenants/" + id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value(slug))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.createdAt").exists());

        mvc.perform(as(platformToken, get("/api/admin/tenants").param("size", "100")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(slug)))
                .andExpect(jsonPath("$.size").value(100));
    }

    @Test
    void adminApiRejectsAnonymousAndTenantUsers() throws Exception {
        mvc.perform(get("/api/admin/tenants"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        SignedUpTenant tenant = signup(mvc);
        mvc.perform(as(tenant.adminToken(), get("/api/admin/tenants")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void duplicateSlugIsConflict() throws Exception {
        String slug = uniqueSlug();
        createTenant(slug);

        mvc.perform(as(platformToken, post("/api/admin/tenants")).contentType(MediaType.APPLICATION_JSON)
                        .content(json("Other", slug)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void invalidSlugIsRejected() throws Exception {
        mvc.perform(as(platformToken, post("/api/admin/tenants")).contentType(MediaType.APPLICATION_JSON)
                        .content(json("Acme", "-Not_Valid-")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("slug"));
    }

    @Test
    void unknownTenantIsNotFound() throws Exception {
        mvc.perform(as(platformToken, get("/api/admin/tenants/" + UUID.randomUUID())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void invalidSortPropertyIsBadRequest() throws Exception {
        mvc.perform(as(platformToken, get("/api/admin/tenants").param("sort", "password")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void suspendingTenantBlocksItsExistingTokensImmediately() throws Exception {
        SignedUpTenant tenant = signup(mvc);

        mvc.perform(as(tenant.adminToken(), get("/api/tenant")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value(tenant.slug()));

        mvc.perform(as(platformToken, post("/api/admin/tenants/" + tenant.tenantId() + "/suspend")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));
        mvc.perform(as(tenant.adminToken(), get("/api/tenant")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TENANT_SUSPENDED"));

        mvc.perform(as(platformToken, post("/api/admin/tenants/" + tenant.tenantId() + "/activate")))
                .andExpect(status().isOk());
        mvc.perform(as(tenant.adminToken(), get("/api/tenant")))
                .andExpect(status().isOk());
    }

    @Test
    void healthIsPublicButOtherActuatorEndpointsAreNot() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
        mvc.perform(as(platformToken, get("/actuator/metrics"))).andExpect(status().isOk());
    }

    private String createTenant(String slug) throws Exception {
        MvcResult result = mvc.perform(as(platformToken, post("/api/admin/tenants"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("Company " + slug, slug)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", startsWith("/api/admin/tenants/")))
                .andReturn();
        String location = result.getResponse().getHeader("Location");
        return location.substring(location.lastIndexOf('/') + 1);
    }

    private static String json(String name, String slug) {
        return """
                {"name": "%s", "slug": "%s"}""".formatted(name, slug);
    }
}
