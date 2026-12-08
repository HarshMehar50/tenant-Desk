package org.example.tenatdesk.tenant;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Points the <em>already running</em> transaction at a tenant.
 * <p>
 * Normally the tenant is known before a transaction starts and {@link TenantAwareTransactionManager}
 * handles it. The exception is signup: the tenant is created inside the transaction, and its first user
 * must be inserted in the same transaction so the two succeed or fail together.
 * Don't use this anywhere else.
 */
@Component
public class TenantTransactionBinder {

    private final JdbcTemplate jdbc;

    public TenantTransactionBinder(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void bindCurrentTransaction(UUID tenantId) {
        jdbc.queryForObject("select set_config('app.current_tenant', ?, true)", String.class, tenantId.toString());
    }
}
