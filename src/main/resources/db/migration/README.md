Flyway migrations: `V<n>__<description>.sql`, e.g. `V3__create_tickets.sql`. Never edit one that has been applied.

## Template for a tenant-scoped table

```sql
CREATE TABLE tickets (
    id         uuid        PRIMARY KEY,
    version    bigint      NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    tenant_id  uuid        NOT NULL REFERENCES tenants (id),
    -- ... feature columns ...
);
CREATE INDEX ix_tickets_tenant ON tickets (tenant_id);   -- every RLS query filters on it
-- References to other tenant-scoped rows include tenant_id, because Postgres checks foreign keys
-- WITHOUT RLS: a plain FK would accept another company's row.
--   CONSTRAINT fk_x_user FOREIGN KEY (tenant_id, user_id) REFERENCES users (tenant_id, id)

SELECT enable_tenant_isolation('tickets');
GRANT SELECT, INSERT, UPDATE, DELETE ON tickets TO ${app_role};
```

The JPA entity extends `tenant.TenantScopedEntity`, and its repository interface is annotated
`@Transactional(readOnly = true)`. Spring Data doesn't make custom query methods (`findByEmail`, ...)
transactional on its own, and outside a transaction the tenant never reaches Postgres, so the query
silently returns nothing (see `UserRepository`).

## How isolation works

- `V2__row_level_security_support.sql` defines `current_tenant_id()` and `enable_tenant_isolation(table)`.
- The policy is `tenant_id = current_tenant_id()` for both reads (`USING`) and writes (`WITH CHECK`).
- The app connects as `tenantdesk_app`: it doesn't own the tables and has no `BYPASSRLS`. Migrations run as the owner.
- `TenantAwareTransactionManager` runs `set_config('app.current_tenant', <id>, true)` at the start of every transaction.
- No tenant set means no rows visible and every insert rejected.
- `${app_role}` is a Flyway placeholder (`spring.flyway.placeholders.app_role`).
