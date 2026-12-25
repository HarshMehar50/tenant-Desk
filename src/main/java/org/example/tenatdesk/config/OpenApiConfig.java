package org.example.tenatdesk.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI 3 description of the API: {@code /v3/api-docs} (JSON), {@code /swagger-ui.html} (UI).
 * Every operation needs a bearer token unless it is marked {@code @SecurityRequirements} (empty),
 * as login and signup are. Turned off in prod unless {@code SPRINGDOC_ENABLED=true}.
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    public static final String BEARER = "bearer-jwt";

    @Bean
    OpenAPI tenantDeskOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("TenantDesk API")
                        .version("v1")
                        .description("""
                                Multi-tenant helpdesk. Sign up (`POST /api/signup`) or log in (`POST /api/auth/login`), \
                                then send the access token as `Authorization: Bearer <token>`. The tenant comes from \
                                the token. Errors are RFC 9457 problem+json with a stable `code` property; \
                                `429 RATE_LIMITED` responses carry `Retry-After`."""))
                .components(new Components().addSecuritySchemes(BEARER, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }
}
