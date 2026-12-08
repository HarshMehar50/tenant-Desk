package org.example.tenatdesk;

import com.jayway.jsonpath.JsonPath;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Helpers for HTTP-level tests: sign up companies, log in, create users. */
public final class ApiTestSupport {

    public static final String PASSWORD = "correct-horse-battery-staple";
    /** Matches the hash in application-test.yml. */
    public static final String PLATFORM_ADMIN_PASSWORD = "local-admin-password";

    private ApiTestSupport() {
    }

    public record SignedUpTenant(UUID tenantId, String slug, UUID adminId, String adminEmail, String adminToken) {
    }

    public static String uniqueSlug() {
        return "co-" + UUID.randomUUID().toString().substring(0, 8);
    }

    public static SignedUpTenant signup(MockMvc mvc) throws Exception {
        return signup(mvc, uniqueSlug(), "owner@example.com", PASSWORD);
    }

    public static SignedUpTenant signup(MockMvc mvc, String slug, String email, String password) throws Exception {
        String body = mvc.perform(post("/api/signup").contentType(MediaType.APPLICATION_JSON).content("""
                        {"companyName": "Company %s", "slug": "%s", "adminName": "Owner",
                         "email": "%s", "password": "%s"}""".formatted(slug, slug, email, password)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return new SignedUpTenant(
                UUID.fromString(JsonPath.read(body, "$.tenant.id")),
                slug,
                UUID.fromString(JsonPath.read(body, "$.user.id")),
                JsonPath.read(body, "$.user.email"),
                JsonPath.read(body, "$.token.accessToken"));
    }

    public static String login(MockMvc mvc, String slug, String email, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                        {"tenant": "%s", "email": "%s", "password": "%s"}""".formatted(slug, email, password)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    public static String platformAdminToken(MockMvc mvc) throws Exception {
        String body = mvc.perform(post("/api/auth/platform/login").contentType(MediaType.APPLICATION_JSON).content("""
                        {"username": "admin", "password": "%s"}""".formatted(PLATFORM_ADMIN_PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    /** Creates a user in the admin's tenant and returns its id. */
    public static UUID createUser(MockMvc mvc, String adminToken, String email, String role) throws Exception {
        String body = mvc.perform(post("/api/users").header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"fullName": "Someone", "email": "%s", "password": "%s", "role": "%s"}"""
                                .formatted(email, PASSWORD, role)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.id"));
    }

    public static String bearer(String token) {
        return "Bearer " + token;
    }

    /** Adds the Authorization header to a request. */
    public static MockHttpServletRequestBuilder as(String token, MockHttpServletRequestBuilder request) {
        return request.header(HttpHeaders.AUTHORIZATION, bearer(token));
    }
}
