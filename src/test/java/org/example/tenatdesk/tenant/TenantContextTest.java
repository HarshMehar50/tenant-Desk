package org.example.tenatdesk.tenant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantContextTest {

    @AfterEach
    void cleanUp() {
        TenantContext.clear();
    }

    @Test
    void emptyByDefault() {
        assertThat(TenantContext.current()).isEmpty();
        assertThatThrownBy(TenantContext::require).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void callAsSetsTenantOnlyForTheCall() {
        UUID tenant = UUID.randomUUID();

        UUID seen = TenantContext.callAs(tenant, TenantContext::require);

        assertThat(seen).isEqualTo(tenant);
        assertThat(TenantContext.current()).isEmpty();
    }

    @Test
    void nestedCallRestoresOuterTenant() {
        UUID outer = UUID.randomUUID();
        UUID inner = UUID.randomUUID();

        TenantContext.runAs(outer, () -> {
            TenantContext.runAs(inner, () -> assertThat(TenantContext.require()).isEqualTo(inner));
            assertThat(TenantContext.require()).isEqualTo(outer);
        });
    }

    @Test
    void restoresEvenWhenActionThrows() {
        assertThatThrownBy(() -> TenantContext.runAs(UUID.randomUUID(), () -> {
            throw new IllegalArgumentException("boom");
        })).isInstanceOf(IllegalArgumentException.class);

        assertThat(TenantContext.current()).isEmpty();
    }

    @Test
    void contextIsPerThread() throws Exception {
        TenantContext.set(UUID.randomUUID());
        UUID[] seenByOtherThread = new UUID[1];

        Thread other = Thread.ofVirtual().start(() -> seenByOtherThread[0] = TenantContext.current().orElse(null));
        other.join();

        assertThat(seenByOtherThread[0]).isNull();
    }
}
