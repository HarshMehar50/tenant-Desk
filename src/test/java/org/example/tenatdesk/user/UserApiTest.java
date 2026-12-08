package org.example.tenatdesk.user;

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

import java.util.UUID;

import static org.example.tenatdesk.ApiTestSupport.PASSWORD;
import static org.example.tenatdesk.ApiTestSupport.as;
import static org.example.tenatdesk.ApiTestSupport.createUser;
import static org.example.tenatdesk.ApiTestSupport.login;
import static org.example.tenatdesk.ApiTestSupport.signup;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Role checks and tenant isolation through the users API. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class UserApiTest {

    @Autowired
    MockMvc mvc;

    SignedUpTenant tenant;
    String agentToken;
    String customerToken;
    UUID agentId;

    @BeforeEach
    void setUp() throws Exception {
        tenant = signup(mvc);
        agentId = createUser(mvc, tenant.adminToken(), "agent@example.com", "AGENT");
        createUser(mvc, tenant.adminToken(), "customer@example.com", "CUSTOMER");
        agentToken = login(mvc, tenant.slug(), "agent@example.com", PASSWORD);
        customerToken = login(mvc, tenant.slug(), "customer@example.com", PASSWORD);
    }

    @Test
    void adminAndAgentCanListUsersCustomerCannot() throws Exception {
        mvc.perform(as(tenant.adminToken(), get("/api/users")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(content().string(not(org.hamcrest.Matchers.containsString("password"))));
        mvc.perform(as(agentToken, get("/api/users"))).andExpect(status().isOk());
        mvc.perform(as(customerToken, get("/api/users")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void everyoneCanSeeThemselves() throws Exception {
        mvc.perform(as(customerToken, get("/api/me")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("customer@example.com"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"));
    }

    @Test
    void onlyAdminCanCreateOrUpdateUsers() throws Exception {
        mvc.perform(as(agentToken, post("/api/users")).contentType(MediaType.APPLICATION_JSON).content("""
                        {"fullName": "X", "email": "x@example.com", "password": "%s", "role": "ADMIN"}"""
                        .formatted(PASSWORD)))
                .andExpect(status().isForbidden());
        mvc.perform(as(agentToken, patch("/api/users/" + agentId)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\": \"ADMIN\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void duplicateEmailInSameTenantIsConflictIgnoringCase() throws Exception {
        mvc.perform(as(tenant.adminToken(), post("/api/users")).contentType(MediaType.APPLICATION_JSON).content("""
                        {"fullName": "Dup", "email": "AGENT@example.com", "password": "%s", "role": "AGENT"}"""
                        .formatted(PASSWORD)))
                .andExpect(status().isConflict());
    }

    @Test
    void adminCannotDemoteOrDisableThemselves() throws Exception {
        String self = "/api/users/" + tenant.adminId();
        mvc.perform(as(tenant.adminToken(), patch(self)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\": \"AGENT\"}"))
                .andExpect(status().isConflict());
        mvc.perform(as(tenant.adminToken(), patch(self)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\": false}"))
                .andExpect(status().isConflict());
    }

    @Test
    void disabledUserCannotSignIn() throws Exception {
        mvc.perform(as(tenant.adminToken(), patch("/api/users/" + agentId)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\": false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                        {"tenant": "%s", "email": "agent@example.com", "password": "%s"}"""
                        .formatted(tenant.slug(), PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void promotedUserGetsNewRoleOnNextLogin() throws Exception {
        mvc.perform(as(tenant.adminToken(), patch("/api/users/" + agentId)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\": \"ADMIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));

        String newToken = login(mvc, tenant.slug(), "agent@example.com", PASSWORD);
        createUser(mvc, newToken, "hired-by-promoted@example.com", "AGENT");
    }

    @Test
    void usersOfAnotherTenantAreInvisible() throws Exception {
        SignedUpTenant other = signup(mvc);
        UUID otherAgent = createUser(mvc, other.adminToken(), "their-agent@example.com", "AGENT");

        mvc.perform(as(tenant.adminToken(), get("/api/users/" + otherAgent)))
                .andExpect(status().isNotFound());
        mvc.perform(as(tenant.adminToken(), patch("/api/users/" + otherAgent))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\": false}"))
                .andExpect(status().isNotFound());
        mvc.perform(as(tenant.adminToken(), get("/api/users").param("size", "100")))
                .andExpect(jsonPath("$.content[*].email", not(hasItem("their-agent@example.com"))));

        // the same email can exist independently in both tenants
        createUser(mvc, other.adminToken(), "agent@example.com", "AGENT");
    }
}
