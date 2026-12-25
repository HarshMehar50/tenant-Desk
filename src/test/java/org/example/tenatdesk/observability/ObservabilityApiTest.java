package org.example.tenatdesk.observability;

import org.example.tenatdesk.ApiTestSupport.SignedUpTenant;
import org.example.tenatdesk.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.example.tenatdesk.ApiTestSupport.as;
import static org.example.tenatdesk.ApiTestSupport.platformAdminToken;
import static org.example.tenatdesk.ApiTestSupport.signup;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Probes, Prometheus metrics and the OpenAPI document, with the actuator on the same port as the API. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class ObservabilityApiTest {

    @Autowired
    MockMvc mvc;

    @Test
    void probesArePublicOnBothPaths() throws Exception {
        for (String path : new String[]{"/actuator/health/liveness", "/actuator/health/readiness", "/livez", "/readyz"}) {
            mvc.perform(get(path))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"));
        }
    }

    @Test
    void prometheusNeedsPlatformAdminWhenOnTheApiPort() throws Exception {
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());

        SignedUpTenant tenant = signup(mvc);
        mvc.perform(as(tenant.adminToken(), get("/actuator/prometheus"))).andExpect(status().isForbidden());

        mvc.perform(as(platformAdminToken(mvc), get("/actuator/prometheus"))).andExpect(status().isOk());
    }

    @Test
    void prometheusExportsBusinessAndHttpMetricsWithoutTenantLabels() throws Exception {
        SignedUpTenant tenant = signup(mvc);
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"tenant\": \"%s\", \"email\": \"owner@example.com\", \"password\": \"nope-nope-nope\"}"
                        .formatted(tenant.slug())));
        mvc.perform(as(tenant.adminToken(), post("/api/tickets")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\": \"Printer\", \"description\": \"On fire\", \"priority\": \"URGENT\"}"))
                .andExpect(status().isCreated());

        mvc.perform(as(platformAdminToken(mvc), get("/actuator/prometheus")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("tenantdesk_auth_logins_total{")))
                .andExpect(content().string(containsString("outcome=\"failure\"")))
                .andExpect(content().string(containsString("tenantdesk_tickets_opened_total{")))
                .andExpect(content().string(containsString("priority=\"URGENT\"")))
                .andExpect(content().string(containsString("http_server_requests_seconds_bucket{")))
                .andExpect(content().string(containsString("application=\"tenantdesk\"")))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString(tenant.tenantId().toString()))));
    }

    @Test
    void openApiDocumentDescribesTheApiAndItsAuth() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("TenantDesk API"))
                .andExpect(jsonPath("$.paths['/api/tickets'].post").exists())
                .andExpect(jsonPath("$.paths['/api/admin/tenants/{id}/plan'].put").exists())
                .andExpect(jsonPath("$.components.securitySchemes['bearer-jwt'].scheme").value("bearer"))
                .andExpect(jsonPath("$.security[0]['bearer-jwt']").exists())
                // login and signup are public: an empty security list overrides the global bearer requirement
                .andExpect(jsonPath("$.paths['/api/auth/login'].post.security", empty()))
                .andExpect(jsonPath("$.paths['/api/signup'].post.security", empty()))
                // actuator endpoints aren't part of the public API document
                .andExpect(jsonPath("$.paths['/actuator/health']").doesNotExist());
    }

    @Test
    void swaggerUiIsServed() throws Exception {
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }
}
