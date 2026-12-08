package org.example.tenatdesk.tenant;

import org.example.tenatdesk.common.web.RequestIdFilter;
import org.example.tenatdesk.config.TenantDeskProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.notNullValue;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = CurrentTenantController.class)
@Import(TenantFilterTest.PropertiesConfig.class)
class TenantFilterTest {

    /** Web slices don't pick up @ConfigurationPropertiesScan, so register the properties the filter needs. */
    @TestConfiguration(proxyBeanMethods = false)
    @EnableConfigurationProperties(TenantDeskProperties.class)
    static class PropertiesConfig {
    }

    private static final UUID TENANT_ID = UUID.randomUUID();

    @Autowired
    MockMvc mvc;
    @MockitoBean
    TenantRepository tenantRepository;
    @MockitoBean
    TenantService tenantService;

    @Test
    void missingHeaderIsRejectedInStandardErrorFormat() throws Exception {
        mvc.perform(get("/api/tenant"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANT_REQUIRED"))
                .andExpect(jsonPath("$.requestId").value(notNullValue()));
    }

    @Test
    void malformedHeaderIsRejected() throws Exception {
        mvc.perform(get("/api/tenant").header("X-Tenant-Id", "acme"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANT_REQUIRED"));
    }

    @Test
    void unknownTenantIsNotFound() throws Exception {
        given(tenantRepository.findById(TENANT_ID)).willReturn(Optional.empty());

        mvc.perform(get("/api/tenant").header("X-Tenant-Id", TENANT_ID.toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TENANT_NOT_FOUND"));
    }

    @Test
    void suspendedTenantIsForbidden() throws Exception {
        Tenant suspended = new Tenant("acme", "Acme");
        suspended.suspend();
        given(tenantRepository.findById(TENANT_ID)).willReturn(Optional.of(suspended));

        mvc.perform(get("/api/tenant").header("X-Tenant-Id", TENANT_ID.toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TENANT_SUSPENDED"));
    }

    @Test
    void activeTenantIsAvailableToTheRequestAndClearedAfterwards() throws Exception {
        Tenant acme = tenantWithId(TENANT_ID);
        given(tenantRepository.findById(TENANT_ID)).willReturn(Optional.of(acme));
        given(tenantService.get(TENANT_ID)).willReturn(acme);

        mvc.perform(get("/api/tenant").header("X-Tenant-Id", TENANT_ID.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("acme"));

        assertThat(TenantContext.current()).isEmpty();
    }

    @Test
    void excludedPathsSkipTenantResolution() throws Exception {
        // no controller is mapped here in this slice, so a 404 (not TENANT_REQUIRED) proves the filter was skipped
        mvc.perform(get("/api/admin/tenants").header(RequestIdFilter.HEADER, "r1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        verifyNoInteractions(tenantRepository);
    }

    /** BaseEntity ids are assigned by Hibernate; set one by reflection for a pure web test. */
    private static Tenant tenantWithId(UUID id) throws Exception {
        Tenant tenant = new Tenant("acme", "Acme");
        var field = org.example.tenatdesk.common.persistence.BaseEntity.class.getDeclaredField("id");
        field.setAccessible(true);
        field.set(tenant, id);
        return tenant;
    }
}
