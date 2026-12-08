-- Users of a tenant (company staff and their customers). Tenant-scoped: protected by row-level security.
CREATE TABLE users (
    id            uuid         PRIMARY KEY,
    version       bigint       NOT NULL,
    created_at    timestamptz  NOT NULL,
    updated_at    timestamptz  NOT NULL,
    tenant_id     uuid         NOT NULL REFERENCES tenants (id),
    email         varchar(254) NOT NULL,
    password_hash varchar(100) NOT NULL,
    full_name     varchar(200) NOT NULL,
    role          varchar(20)  NOT NULL,
    enabled       boolean      NOT NULL,
    -- the same email may exist in different companies, but only once per company
    CONSTRAINT uk_users_tenant_email UNIQUE (tenant_id, email),
    CONSTRAINT ck_users_email_lowercase CHECK (email = lower(email)),
    CONSTRAINT ck_users_role CHECK (role IN ('ADMIN', 'AGENT', 'CUSTOMER'))
);
-- uk_users_tenant_email's index starts with tenant_id, so it also serves the RLS filter

SELECT enable_tenant_isolation('users');
GRANT SELECT, INSERT, UPDATE ON users TO ${app_role};
