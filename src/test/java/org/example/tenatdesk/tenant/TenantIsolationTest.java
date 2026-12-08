package org.example.tenatdesk.tenant;

import org.example.tenatdesk.TestcontainersConfiguration;
import org.example.tenatdesk.tenant.dto.CreateTenantRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Proves tenant isolation is enforced by Postgres itself, not only by application code.
 * Most checks use raw SQL through JdbcTemplate, which skips every JPA convenience: if these
 * pass, a buggy query in a future feature still can't reach another tenant's rows.
 * <p>
 * The pool is limited to one connection so consecutive transactions reuse the same connection;
 * that is what makes the "doesn't leak to the next transaction" test meaningful.
 */
@SpringBootTest(properties = "spring.datasource.hikari.maximum-pool-size=1")
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class TenantIsolationTest {

    @Autowired
    TenantService tenantService;
    @Autowired
    TenantScopedTestEntityRepository repository;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    TransactionTemplate tx;

    UUID tenantA;
    UUID tenantB;
    UUID rowOfA;
    UUID rowOfB;

    @BeforeEach
    void seed() {
        tenantA = newTenant();
        tenantB = newTenant();
        rowOfA = TenantContext.callAs(tenantA, () -> {
            repository.save(new TenantScopedTestEntity("a-2"));
            return repository.save(new TenantScopedTestEntity("a-1")).getId();
        });
        rowOfB = TenantContext.callAs(tenantB, () -> repository.save(new TenantScopedTestEntity("b-1")).getId());
    }

    @Test
    void appConnectsAsRoleThatCannotBypassRls() {
        Map<String, Object> role = jdbc.queryForMap(
                "select current_user as name, rolsuper, rolbypassrls from pg_roles where rolname = current_user");

        assertThat(role.get("name")).isEqualTo(TestcontainersConfiguration.APP_ROLE);
        assertThat(role.get("rolsuper")).isEqualTo(false);
        assertThat(role.get("rolbypassrls")).isEqualTo(false);
    }

    @Test
    void eachTenantSeesOnlyItsOwnRows() {
        List<TenantScopedTestEntity> seenByA = TenantContext.callAs(tenantA, repository::findAll);
        List<TenantScopedTestEntity> seenByB = TenantContext.callAs(tenantB, repository::findAll);

        assertThat(seenByA).extracting(TenantScopedTestEntity::getName).containsExactlyInAnyOrder("a-1", "a-2");
        assertThat(seenByA).allMatch(e -> e.getTenantId().equals(tenantA));
        assertThat(seenByB).extracting(TenantScopedTestEntity::getName).containsExactly("b-1");
    }

    @Test
    void lookupByIdOfAnotherTenantsRowFindsNothing() {
        assertThat(TenantContext.callAs(tenantA, () -> repository.findById(rowOfB))).isEmpty();
        assertThat(TenantContext.callAs(tenantA, () -> repository.findById(rowOfA))).isPresent();
    }

    @Test
    void withoutTenantNothingIsVisible() {
        assertThat(repository.count()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from tenant_scoped_test_entity", Long.class)).isZero();
    }

    @Test
    void rawSqlCannotReadUpdateOrDeleteAnotherTenantsRows() {
        TenantContext.runAs(tenantA, () -> tx.executeWithoutResult(status -> {
            assertThat(jdbc.queryForObject(
                    "select count(*) from tenant_scoped_test_entity where id = ?", Long.class, rowOfB)).isZero();
            assertThat(jdbc.update(
                    "update tenant_scoped_test_entity set name = 'hacked' where id = ?", rowOfB)).isZero();
            assertThat(jdbc.update("delete from tenant_scoped_test_entity where id = ?", rowOfB)).isZero();
            // positive control: the same statement works on A's own row
            assertThat(jdbc.update(
                    "update tenant_scoped_test_entity set name = 'a-1 renamed' where id = ?", rowOfA)).isOne();
        }));

        String bName = TenantContext.callAs(tenantB, () -> repository.findById(rowOfB).orElseThrow().getName());
        assertThat(bName).isEqualTo("b-1");
    }

    @Test
    void cannotInsertRowForAnotherTenant() {
        assertThatThrownBy(() -> TenantContext.runAs(tenantA, () -> tx.executeWithoutResult(status ->
                jdbc.update("""
                        insert into tenant_scoped_test_entity (id, version, created_at, updated_at, tenant_id, name)
                        values (?, 0, now(), now(), ?, 'planted')""", UUID.randomUUID(), tenantB))))
                .isInstanceOf(DataAccessException.class)
                .rootCause().hasMessageContaining("violates row-level security policy");
    }

    @Test
    void cannotMoveOwnRowToAnotherTenant() {
        assertThatThrownBy(() -> TenantContext.runAs(tenantA, () -> tx.executeWithoutResult(status ->
                jdbc.update("update tenant_scoped_test_entity set tenant_id = ? where id = ?", tenantB, rowOfA))))
                .isInstanceOf(DataAccessException.class)
                .rootCause().hasMessageContaining("violates row-level security policy");
    }

    @Test
    void tenantSettingDoesNotLeakIntoNextTransaction() {
        long countForA = TenantContext.callAs(tenantA, () -> repository.count());
        assertThat(countForA).isEqualTo(2);

        String leftover = tx.execute(status ->
                jdbc.queryForObject("select current_setting('app.current_tenant', true)", String.class));

        assertThat(leftover).isNullOrEmpty();
        assertThat(repository.count()).isZero();
    }

    @Test
    void newEntityTakesTenantFromContext() {
        TenantScopedTestEntity saved = TenantContext.callAs(tenantB,
                () -> repository.save(new TenantScopedTestEntity("b-2")));

        assertThat(saved.getTenantId()).isEqualTo(tenantB);
    }

    @Test
    void savingWithoutTenantFails() {
        assertThatThrownBy(() -> repository.save(new TenantScopedTestEntity("orphan")))
                .hasStackTraceContaining("No tenant in context");
    }

    private UUID newTenant() {
        String slug = "t-" + UUID.randomUUID().toString().substring(0, 8);
        return tenantService.create(new CreateTenantRequest("Tenant " + slug, slug)).getId();
    }
}
