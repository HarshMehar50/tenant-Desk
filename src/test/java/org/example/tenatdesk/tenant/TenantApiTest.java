package org.example.tenatdesk.tenant;

import org.example.tenatdesk.TestcontainersConfiguration;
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

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** End-to-end through HTTP, the real filter chain and Postgres. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class TenantApiTest {

    @Autowired
    MockMvc mvc;

    @Test
    void createGetAndListTenant() throws Exception {
        String slug = uniqueSlug();
        String id = createTenant(slug);

        mvc.perform(get("/api/admin/tenants/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value(slug))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.createdAt").exists());

        mvc.perform(get("/api/admin/tenants").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(slug)))
                .andExpect(jsonPath("$.size").value(100));
    }

    @Test
    void duplicateSlugIsConflict() throws Exception {
        String slug = uniqueSlug();
        createTenant(slug);

        mvc.perform(post("/api/admin/tenants").contentType(MediaType.APPLICATION_JSON)
                        .content(json("Other", slug)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void invalidSlugIsRejected() throws Exception {
        mvc.perform(post("/api/admin/tenants").contentType(MediaType.APPLICATION_JSON)
                        .content(json("Acme", "-Not_Valid-")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("slug"));
    }

    @Test
    void unknownTenantIsNotFound() throws Exception {
        mvc.perform(get("/api/admin/tenants/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void invalidSortPropertyIsBadRequest() throws Exception {
        mvc.perform(get("/api/admin/tenants").param("sort", "password"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void tenantHeaderResolvesCurrentTenantAndSuspensionBlocksIt() throws Exception {
        String slug = uniqueSlug();
        String id = createTenant(slug);

        mvc.perform(get("/api/tenant").header("X-Tenant-Id", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value(slug));

        mvc.perform(post("/api/admin/tenants/" + id + "/suspend"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));
        mvc.perform(get("/api/tenant").header("X-Tenant-Id", id))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TENANT_SUSPENDED"));

        mvc.perform(post("/api/admin/tenants/" + id + "/activate"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/tenant").header("X-Tenant-Id", id))
                .andExpect(status().isOk());
    }

    @Test
    void actuatorHealthNeedsNoTenant() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
    }

    private String createTenant(String slug) throws Exception {
        MvcResult result = mvc.perform(post("/api/admin/tenants").contentType(MediaType.APPLICATION_JSON)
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

    private static String uniqueSlug() {
        return "acme-" + UUID.randomUUID().toString().substring(0, 8);
    }
}
