-- Test-only table used by BaseEntityTest. Repeatable migration, so it always runs after the real ones.
CREATE TABLE IF NOT EXISTS audited_test_entity (
    id         uuid        PRIMARY KEY,
    version    bigint      NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    name       varchar(255)
);

GRANT SELECT, INSERT, UPDATE, DELETE ON audited_test_entity TO ${app_role};
