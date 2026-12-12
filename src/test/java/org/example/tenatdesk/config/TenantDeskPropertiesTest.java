package org.example.tenatdesk.config;

import org.example.tenatdesk.tenant.TenantPlan;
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
            assertThat(props.rateLimit().perMinute(TenantPlan.FREE)).isEqualTo(60);
            assertThat(props.rateLimit().perMinute(TenantPlan.PRO)).isEqualTo(600);
            assertThat(props.rateLimit().authPerMinutePerIp()).isEqualTo(10);
        });
    }

    @Test
    void valuesAreBoundFromProperties() {
        runner.withPropertyValues(
                        "tenantdesk.tenancy.header-name=X-Org",
                        "tenantdesk.rate-limit.enabled=false",
                        "tenantdesk.rate-limit.free-plan-per-minute=30",
                        "tenantdesk.rate-limit.pro-plan-per-minute=300")
                .run(context -> {
                    TenantDeskProperties props = context.getBean(TenantDeskProperties.class);
                    assertThat(props.tenancy().headerName()).isEqualTo("X-Org");
                    assertThat(props.rateLimit().enabled()).isFalse();
                    assertThat(props.rateLimit().perMinute(TenantPlan.FREE)).isEqualTo(30);
                    assertThat(props.rateLimit().perMinute(TenantPlan.PRO)).isEqualTo(300);
                });
    }

    @Test
    void invalidValuesFailStartup() {
        runner.withPropertyValues("tenantdesk.rate-limit.free-plan-per-minute=0")
                .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues("tenantdesk.tenancy.header-name= ")
                .run(context -> assertThat(context).hasFailed());
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(TenantDeskProperties.class)
    static class Config {
    }
}
