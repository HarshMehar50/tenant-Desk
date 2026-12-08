package org.example.tenatdesk.tenant;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.Session;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.vendor.HibernateJpaDialect;
import org.springframework.transaction.TransactionDefinition;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;

/**
 * A {@link JpaTransactionManager} that tells Postgres which tenant every transaction belongs to.
 * <p>
 * Right after {@code BEGIN} it runs {@code set_config('app.current_tenant', <id>, true)} on the
 * transaction's connection. The {@code true} makes it {@code SET LOCAL}: Postgres drops the value at
 * {@code COMMIT}/{@code ROLLBACK}, so it can't leak to the next user of a pooled connection.
 * The row-level security policies read it through {@code current_tenant_id()}.
 * <p>
 * With no tenant in {@link TenantContext} it sets an empty value, and the policies then match no rows.
 * JPA repositories and {@code JdbcTemplate} calls inside the same transaction share the connection,
 * so both are covered.
 */
public class TenantAwareTransactionManager extends JpaTransactionManager {

    public TenantAwareTransactionManager(EntityManagerFactory emf) {
        super(emf);
    }

    @Override
    public void afterPropertiesSet() {
        super.afterPropertiesSet();   // adopts the EntityManagerFactory's dialect, so override it after
        setJpaDialect(new TenantAwareJpaDialect());
    }

    /**
     * Doing the work inside {@code beginTransaction} means a failure here aborts the transaction
     * cleanly: JpaTransactionManager rolls back and closes the EntityManager.
     */
    static class TenantAwareJpaDialect extends HibernateJpaDialect {

        static final String SET_TENANT_SQL = "select set_config('app.current_tenant', ?, true)";

        @Override
        public Object beginTransaction(EntityManager em, TransactionDefinition definition) throws SQLException {
            Object transactionData = super.beginTransaction(em, definition);
            String tenantId = TenantContext.current().map(UUID::toString).orElse("");
            em.unwrap(Session.class).doWork(connection -> {
                try (PreparedStatement statement = connection.prepareStatement(SET_TENANT_SQL)) {
                    statement.setString(1, tenantId);
                    statement.execute();
                }
            });
            return transactionData;
        }
    }
}
