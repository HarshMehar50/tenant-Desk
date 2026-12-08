-- Runs once when a Postgres container is first created (local docker-compose and Testcontainers).
--
-- Two roles:
--   tenantdesk_owner (POSTGRES_USER)  owns the tables, runs Flyway migrations
--   tenantdesk_app                    what the application connects as: not superuser, not owner,
--                                     no BYPASSRLS, so row-level security always applies to it
-- Table privileges are granted to tenantdesk_app by the Flyway migrations themselves.
--
-- On RDS, create the app role the same way (once, as the master user) before the first deploy.
CREATE ROLE tenantdesk_app LOGIN PASSWORD 'tenantdesk_app' NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;
GRANT USAGE ON SCHEMA public TO tenantdesk_app;
