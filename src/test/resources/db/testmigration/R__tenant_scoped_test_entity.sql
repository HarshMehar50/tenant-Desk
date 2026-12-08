-- Test-only tenant-scoped table used by TenantIsolationTest. Built exactly like a real
-- tenant-scoped table (see db/migration/README.md), so the test exercises the real RLS setup.
CREATE TABLE tenant_scoped_test_entity (
    id         uuid        PRIMARY KEY,
    version    bigint      NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    tenant_id  uuid        NOT NULL REFERENCES tenants (id),
    name       varchar(255)
);
CREATE INDEX ix_tenant_scoped_test_entity_tenant ON tenant_scoped_test_entity (tenant_id);

SELECT enable_tenant_isolation('tenant_scoped_test_entity');
GRANT SELECT, INSERT, UPDATE, DELETE ON tenant_scoped_test_entity TO ${app_role};
