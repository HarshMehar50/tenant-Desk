package org.example.tenatdesk.security;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.example.tenatdesk.ApiTestSupport.SignedUpTenant;
import org.example.tenatdesk.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static org.example.tenatdesk.ApiTestSupport.PASSWORD;
import static org.example.tenatdesk.ApiTestSupport.as;
import static org.example.tenatdesk.ApiTestSupport.login;
import static org.example.tenatdesk.ApiTestSupport.platformAdminToken;
import static org.example.tenatdesk.ApiTestSupport.signup;
import static org.example.tenatdesk.ApiTestSupport.uniqueSlug;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class AuthApiTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    JwtEncoder jwtEncoder;

    // --- signup ------------------------------------------------------------------------------

    @Test
    void signupCreatesTenantAndAdminAndSignsThemIn() throws Exception {
        String slug = uniqueSlug();
        SignedUpTenant tenant = signup(mvc, slug, "Owner@Example.COM", PASSWORD);

        assertThat(tenant.adminEmail()).isEqualTo("owner@example.com");
        mvc.perform(as(tenant.adminToken(), get("/api/me")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.tenantId").value(tenant.tenantId().toString()))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        mvc.perform(as(tenant.adminToken(), get("/api/tenant")))
                .andExpect(jsonPath("$.slug").value(slug));
    }

    @Test
    void signupWithTakenSlugIsConflict() throws Exception {
        SignedUpTenant existing = signup(mvc);

        signupRequest(existing.slug(), PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void signupWithShortPasswordIsRejected() throws Exception {
        signupRequest(uniqueSlug(), "short")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("password"));
    }

    // --- login -------------------------------------------------------------------------------

    @Test
    void loginIssuesWorkingTokenAndEmailIsCaseInsensitive() throws Exception {
        SignedUpTenant tenant = signup(mvc);

        String token = login(mvc, tenant.slug(), "OWNER@example.com", PASSWORD);

        mvc.perform(as(token, get("/api/me")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(tenant.adminId().toString()));
    }

    @Test
    void everyLoginFailureLooksTheSame() throws Exception {
        SignedUpTenant tenant = signup(mvc);

        for (String[] attempt : List.of(
                new String[]{tenant.slug(), "owner@example.com", "wrong-password-123"},
                new String[]{tenant.slug(), "nobody@example.com", PASSWORD},
                new String[]{"no-such-company", "owner@example.com", PASSWORD})) {
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                            {"tenant": "%s", "email": "%s", "password": "%s"}"""
                            .formatted(attempt[0], attempt[1], attempt[2])))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                    .andExpect(jsonPath("$.detail").value("Invalid credentials"));
        }
    }

    @Test
    void sameEmailInTwoCompaniesSignsIntoTheRightOne() throws Exception {
        SignedUpTenant first = signup(mvc, uniqueSlug(), "shared@example.com", "first-company-password");
        SignedUpTenant second = signup(mvc, uniqueSlug(), "shared@example.com", "second-company-password");

        String token = login(mvc, second.slug(), "shared@example.com", "second-company-password");
        mvc.perform(as(token, get("/api/tenant"))).andExpect(jsonPath("$.slug").value(second.slug()));

        // the first company's password doesn't work for the second company
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                        {"tenant": "%s", "email": "shared@example.com", "password": "first-company-password"}"""
                        .formatted(second.slug())))
                .andExpect(status().isUnauthorized());
        assertThat(first.tenantId()).isNotEqualTo(second.tenantId());
    }

    @Test
    void platformLoginRejectsWrongPassword() throws Exception {
        mvc.perform(post("/api/auth/platform/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\": \"admin\", \"password\": \"guess-guess-guess\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    // --- token validation --------------------------------------------------------------------

    @Test
    void missingTokenIsUnauthorizedInStandardFormat() throws Exception {
        mvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.requestId").value(notNullValue()));
    }

    @Test
    void malformedTokenIsUnauthorized() throws Exception {
        mvc.perform(as("not-a-jwt", get("/api/me")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void expiredTokenIsUnauthorized() throws Exception {
        SignedUpTenant tenant = signup(mvc);
        String expired = sign(jwtEncoder, claimsFor(tenant, "tenantdesk",
                Instant.now().minusSeconds(7200), Instant.now().minusSeconds(3600)));

        mvc.perform(as(expired, get("/api/me"))).andExpect(status().isUnauthorized());
    }

    @Test
    void tokenSignedWithAnotherKeyIsUnauthorized() throws Exception {
        SignedUpTenant tenant = signup(mvc);
        JwtEncoder attackerEncoder = new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(
                "attacker-controlled-key-0123456789-abcdef".getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        String forged = sign(attackerEncoder, claimsFor(tenant, "tenantdesk",
                Instant.now(), Instant.now().plusSeconds(600)));

        mvc.perform(as(forged, get("/api/me"))).andExpect(status().isUnauthorized());
    }

    @Test
    void tokenFromAnotherIssuerIsUnauthorized() throws Exception {
        SignedUpTenant tenant = signup(mvc);
        String token = sign(jwtEncoder, claimsFor(tenant, "someone-else",
                Instant.now(), Instant.now().plusSeconds(600)));

        mvc.perform(as(token, get("/api/me"))).andExpect(status().isUnauthorized());
    }

    // --- tenant from token -------------------------------------------------------------------

    @Test
    void tenantHeaderMustMatchToken() throws Exception {
        SignedUpTenant mine = signup(mvc);
        SignedUpTenant other = signup(mvc);

        mvc.perform(as(mine.adminToken(), get("/api/tenant")).header("X-Tenant-Id", mine.tenantId().toString()))
                .andExpect(status().isOk());
        mvc.perform(as(mine.adminToken(), get("/api/tenant")).header("X-Tenant-Id", other.tenantId().toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TENANT_MISMATCH"));
    }

    @Test
    void platformAdminTokenCannotUseTenantEndpoints() throws Exception {
        String platformToken = platformAdminToken(mvc);

        mvc.perform(as(platformToken, get("/api/me")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void loginResponseDescribesToken() throws Exception {
        SignedUpTenant tenant = signup(mvc);
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                        {"tenant": "%s", "email": "owner@example.com", "password": "%s"}"""
                        .formatted(tenant.slug(), PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(body, "$.accessToken")).isNotBlank();
    }

    private ResultActions signupRequest(String slug, String password) throws Exception {
        return mvc.perform(post("/api/signup").contentType(MediaType.APPLICATION_JSON).content("""
                {"companyName": "Acme", "slug": "%s", "adminName": "Owner",
                 "email": "owner@example.com", "password": "%s"}""".formatted(slug, password)));
    }

    private static JwtClaimsSet claimsFor(SignedUpTenant tenant, String issuer, Instant issuedAt, Instant expiresAt) {
        return JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(tenant.adminId().toString())
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .claim(TokenClaims.TENANT_ID, tenant.tenantId().toString())
                .claim(TokenClaims.ROLES, List.of("ADMIN"))
                .build();
    }

    private static String sign(JwtEncoder encoder, JwtClaimsSet claims) {
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
