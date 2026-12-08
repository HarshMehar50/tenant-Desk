-- Tenant registry. This table is platform-level (not tenant-scoped), so it has no row-level security:
-- the app must be able to look up any tenant to resolve an incoming request.
CREATE TABLE tenants (
    id         uuid         PRIMARY KEY,
    version    bigint       NOT NULL,
    created_at timestamptz  NOT NULL,
    updated_at timestamptz  NOT NULL,
    slug       varchar(63)  NOT NULL,
    name       varchar(200) NOT NULL,
    status     varchar(20)  NOT NULL,
    CONSTRAINT uk_tenants_slug UNIQUE (slug),
    CONSTRAINT ck_tenants_slug CHECK (slug ~ '^[a-z0-9]([a-z0-9-]{1,61}[a-z0-9])$'),
    CONSTRAINT ck_tenants_status CHECK (status IN ('ACTIVE', 'SUSPENDED'))
);

GRANT SELECT, INSERT, UPDATE ON tenants TO ${app_role};
