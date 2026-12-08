-- Row-level security building blocks, used by every tenant-scoped table.
--
-- The application sets the tenant once per transaction:
--     SELECT set_config('app.current_tenant', '<tenant uuid>', true)   -- true = SET LOCAL
-- (see tenant/TenantAwareTransactionManager). The setting disappears at COMMIT/ROLLBACK,
-- so a pooled connection can never carry one tenant's id into another request.

-- The current tenant, or NULL when none is set. NULL never equals anything, so with no tenant
-- a policy matches no rows: reads return nothing and writes are rejected (fail closed).
-- NULLIF handles the '' that Postgres reports once a SET LOCAL value has been reset.
CREATE FUNCTION current_tenant_id() RETURNS uuid
    LANGUAGE sql STABLE PARALLEL SAFE
AS $$
    SELECT NULLIF(current_setting('app.current_tenant', true), '')::uuid
$$;

-- Turns on isolation for a table that has a tenant_id column. Call it in the migration that
-- creates the table:   SELECT enable_tenant_isolation('tickets');
--   ENABLE  - policies apply to normal roles
--   FORCE   - policies apply to the table owner too (defence in depth)
--   USING   - which existing rows are visible / updatable / deletable
--   WITH CHECK - which rows may be inserted or updated into
CREATE FUNCTION enable_tenant_isolation(tbl regclass) RETURNS void
    LANGUAGE plpgsql
AS $$
BEGIN
    EXECUTE format('ALTER TABLE %s ENABLE ROW LEVEL SECURITY', tbl);
    EXECUTE format('ALTER TABLE %s FORCE ROW LEVEL SECURITY', tbl);
    EXECUTE format(
        'CREATE POLICY tenant_isolation ON %s '
        'USING (tenant_id = current_tenant_id()) '
        'WITH CHECK (tenant_id = current_tenant_id())', tbl);
END
$$;

-- Only migrations should call this.
REVOKE EXECUTE ON FUNCTION enable_tenant_isolation(regclass) FROM PUBLIC;
