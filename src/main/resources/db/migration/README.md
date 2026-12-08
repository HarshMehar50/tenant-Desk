Flyway migrations: `V<n>__<description>.sql`, e.g. `V1__create_tenants.sql`.

Row-level security plan:
- Every tenant-owned table gets a `tenant_id uuid not null` column.
- `ALTER TABLE ... ENABLE ROW LEVEL SECURITY; ALTER TABLE ... FORCE ROW LEVEL SECURITY;`
- Policy: `USING (tenant_id = current_setting('app.current_tenant')::uuid)`
- The app connects as `tenantdesk_app` (no BYPASSRLS, not the table owner) and runs
  `SET LOCAL app.current_tenant = '<id>'` at the start of each transaction.
- Migrations run as the owner role (`tenantdesk_owner`).
