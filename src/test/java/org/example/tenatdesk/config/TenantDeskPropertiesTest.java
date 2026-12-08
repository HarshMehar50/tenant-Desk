package org.example.tenatdesk.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class TenantDeskPropertiesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(Config.class);

    @Test
    void defaultsApplyWhenNothingIsSet() {
        runner.run(context -> {
            TenantDeskProperties props = context.getBean(TenantDeskProperties.class);
            assertThat(props.tenancy().headerName()).isEqualTo("X-Tenant-Id");
            assertThat(props.tenancy().excludedPaths()).contains("/actuator/**", "/api/admin/**");
            assertThat(props.rateLimit().enabled()).isTrue();
            assertThat(props.rateLimit().defaultRequestsPerMinute()).isEqualTo(120);
        });
    }

    @Test
    void valuesAreBoundFromProperties() {
        runner.withPropertyValues(
                        "tenantdesk.tenancy.header-name=X-Org",
                        "tenantdesk.rate-limit.enabled=false",
                        "tenantdesk.rate-limit.default-requests-per-minute=30")
                .run(context -> {
                    TenantDeskProperties props = context.getBean(TenantDeskProperties.class);
                    assertThat(props.tenancy().headerName()).isEqualTo("X-Org");
                    assertThat(props.rateLimit().enabled()).isFalse();
                    assertThat(props.rateLimit().defaultRequestsPerMinute()).isEqualTo(30);
                });
    }

    @Test
    void invalidValuesFailStartup() {
        runner.withPropertyValues("tenantdesk.rate-limit.default-requests-per-minute=0")
                .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues("tenantdesk.tenancy.header-name= ")
                .run(context -> assertThat(context).hasFailed());
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(TenantDeskProperties.class)
    static class Config {
    }
}
