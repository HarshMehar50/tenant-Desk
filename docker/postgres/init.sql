-- Runs once when the local Postgres container is first created.
-- Owner role runs migrations; app role is subject to row-level security.
CREATE ROLE tenantdesk_app LOGIN PASSWORD 'tenantdesk_app' NOSUPERUSER NOBYPASSRLS;
GRANT CONNECT ON DATABASE tenantdesk TO tenantdesk_app;
GRANT USAGE ON SCHEMA public TO tenantdesk_app;
ALTER DEFAULT PRIVILEGES FOR ROLE tenantdesk_owner IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO tenantdesk_app;
ALTER DEFAULT PRIVILEGES FOR ROLE tenantdesk_owner IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO tenantdesk_app;
