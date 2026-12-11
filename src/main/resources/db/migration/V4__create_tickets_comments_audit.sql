-- Phase 4: tickets, comments, per-tenant ticket numbers and the audit log. All tenant-scoped (RLS).
--
-- Cross-tenant references are blocked by the database, not just the app: Postgres checks foreign keys
-- WITHOUT row-level security, so a plain FK "assignee_id -> users(id)" would accept another company's
-- user. Every reference to a tenant-scoped row therefore includes tenant_id: (tenant_id, x_id) -> (tenant_id, id).

ALTER TABLE users ADD CONSTRAINT uk_users_tenant_id UNIQUE (tenant_id, id);

-- Ticket numbers start at 1 for each company. One row per tenant; allocating a number updates the row,
-- which locks it until the transaction ends, so concurrent creations queue up and never get the same number.
CREATE TABLE ticket_counters (
    tenant_id   uuid   PRIMARY KEY REFERENCES tenants (id),
    last_number bigint NOT NULL
);
SELECT enable_tenant_isolation('ticket_counters');
GRANT SELECT, INSERT, UPDATE ON ticket_counters TO ${app_role};

CREATE TABLE tickets (
    id           uuid         PRIMARY KEY,
    version      bigint       NOT NULL,
    created_at   timestamptz  NOT NULL,
    updated_at   timestamptz  NOT NULL,
    tenant_id    uuid         NOT NULL REFERENCES tenants (id),
    number       bigint       NOT NULL,
    subject      varchar(200) NOT NULL,
    description  text         NOT NULL,
    status       varchar(20)  NOT NULL,
    priority     varchar(20)  NOT NULL,
    requester_id uuid         NOT NULL,
    assignee_id  uuid,
    resolved_at  timestamptz,
    CONSTRAINT uk_tickets_tenant_number UNIQUE (tenant_id, number),
    CONSTRAINT uk_tickets_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_tickets_requester FOREIGN KEY (tenant_id, requester_id) REFERENCES users (tenant_id, id),
    CONSTRAINT fk_tickets_assignee FOREIGN KEY (tenant_id, assignee_id) REFERENCES users (tenant_id, id),
    CONSTRAINT ck_tickets_status CHECK (status IN ('OPEN', 'PENDING', 'RESOLVED', 'CLOSED')),
    CONSTRAINT ck_tickets_priority CHECK (priority IN ('LOW', 'NORMAL', 'HIGH', 'URGENT'))
);
CREATE INDEX ix_tickets_tenant_status ON tickets (tenant_id, status);
CREATE INDEX ix_tickets_tenant_assignee ON tickets (tenant_id, assignee_id);
CREATE INDEX ix_tickets_tenant_requester ON tickets (tenant_id, requester_id);
CREATE INDEX ix_tickets_tenant_created ON tickets (tenant_id, created_at);
SELECT enable_tenant_isolation('tickets');
GRANT SELECT, INSERT, UPDATE, DELETE ON tickets TO ${app_role};

CREATE TABLE ticket_comments (
    id         uuid        PRIMARY KEY,
    version    bigint      NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    tenant_id  uuid        NOT NULL REFERENCES tenants (id),
    ticket_id  uuid        NOT NULL,
    author_id  uuid        NOT NULL,
    body       text        NOT NULL,
    internal   boolean     NOT NULL,   -- internal note: visible to staff only
    CONSTRAINT fk_comments_ticket FOREIGN KEY (tenant_id, ticket_id)
        REFERENCES tickets (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_comments_author FOREIGN KEY (tenant_id, author_id) REFERENCES users (tenant_id, id)
);
CREATE INDEX ix_comments_tenant_ticket ON ticket_comments (tenant_id, ticket_id, created_at);
SELECT enable_tenant_isolation('ticket_comments');
GRANT SELECT, INSERT, UPDATE, DELETE ON ticket_comments TO ${app_role};

-- Who changed what. Append-only: the app role may insert and read, never update or delete.
-- No FK to the entity, so history survives when the ticket is deleted.
CREATE TABLE audit_events (
    id          uuid        PRIMARY KEY,
    version     bigint      NOT NULL,
    created_at  timestamptz NOT NULL,
    updated_at  timestamptz NOT NULL,
    tenant_id   uuid        NOT NULL REFERENCES tenants (id),
    actor_id    uuid,                   -- null for system actions (e.g. signup)
    action      varchar(40) NOT NULL,
    entity_type varchar(40) NOT NULL,
    entity_id   uuid        NOT NULL,
    field       varchar(40),            -- set for field changes
    old_value   text,
    new_value   text
);
CREATE INDEX ix_audit_tenant_entity ON audit_events (tenant_id, entity_type, entity_id, created_at);
CREATE INDEX ix_audit_tenant_created ON audit_events (tenant_id, created_at);
SELECT enable_tenant_isolation('audit_events');
GRANT SELECT, INSERT ON audit_events TO ${app_role};
