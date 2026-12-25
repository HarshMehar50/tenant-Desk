# TenantDesk

Multi-tenant helpdesk SaaS backend (a mini Freshdesk). Each company (tenant) has its own isolated data.

## Target architecture

```
Route 53 (api.<domain>) ──► ALB (HTTPS, ACM cert) ──► EKS: tenantdesk pods (HPA)
                                                         │          │
                                         RDS PostgreSQL (RLS)   ElastiCache Redis
                                                         │       (cache + per-tenant rate limits)
                                             Secrets Manager (DB credentials, via IRSA)
```

| Concern | Choice |
|---|---|
| App | Spring Boot 4.2, Java 21 (virtual threads) |
| Tenant isolation | PostgreSQL row-level security, `app.current_tenant` set per transaction |
| Schema | Flyway (`src/main/resources/db/migration`) |
| Rate limiting | Bucket4j on Redis, one bucket per tenant |
| Observability | Micrometer → Prometheus, OpenTelemetry tracing (OTLP), JSON logs with trace/request/tenant ids |
| API docs | OpenAPI 3 via springdoc (`/v3/api-docs`, `/swagger-ui.html`) |
| Secrets | AWS Secrets Manager via Spring Cloud AWS (`prod` profile) |
| Deploy | Docker → ECR → EKS with the Helm chart in `deploy/helm/tenantdesk` |
| Infra | Terraform in `infra/terraform` |

## Layout

```
src/main/java/org/example/tenatdesk/
  config/      Spring configuration
  tenant/      tenant resolution, TenantContext, RLS session setup
  ratelimit/   per-tenant rate limiting
  user/        users and roles within a tenant
  ticket/      helpdesk domain
  common/      shared base classes, error handling, business metrics
src/main/resources/
  application.yml          shared config
  application-local.yml    docker-compose backing services
  application-prod.yml     EKS + Secrets Manager
  db/migration/            Flyway SQL
docker/postgres/init.sql   creates the RLS-restricted app role locally
deploy/helm/tenantdesk/    Deployment, Service, ALB Ingress, HPA, PDB, ServiceAccount (IRSA), ServiceMonitor
deploy/kind/               local Kubernetes: kind cluster, in-cluster Postgres/Redis, up/down scripts
infra/terraform/           VPC, EKS, RDS, ElastiCache, Secrets, Route 53, ACM (skeleton)
```

## Local development

Prerequisites: JDK 21, Docker Desktop.

```bash
docker compose up -d          # Postgres 17 + Redis 7
./mvnw spring-boot:run        # runs with the "local" profile
curl localhost:8080/actuator/health
# API docs: http://localhost:8080/swagger-ui.html
```

Tests use Testcontainers, so Docker must be running: `./mvnw verify`.

Two database roles exist locally:
- `tenantdesk_owner` owns the tables and runs Flyway migrations.
- `tenantdesk_app` is what the app connects as. It is not the owner and has no `BYPASSRLS`, so RLS policies apply to it.

## Conventions

- **Errors** are RFC 9457 problem responses (`application/problem+json`) from `common/error/GlobalExceptionHandler`,
  always with `code` (stable, from `ErrorCode`), `requestId` and `timestamp`; validation errors add `errors[]`.
  Throw `ResourceNotFoundException`, `ConflictException` or `ApiException(ErrorCode, message)`, never return error bodies by hand.
  Messages are shown to clients, so keep SQL and internal details out of them.
- **Entities** extend `common/persistence/BaseEntity`: UUIDv7 `id`, `version` (optimistic locking), `created_at`, `updated_at`.
  Every table needs those four columns in its Flyway migration.
- **Request ids**: `X-Request-Id` is accepted or generated, echoed in the response, and present on every log line.
- **Config**: add new settings to `config/TenantDeskProperties` or `config/AuthProperties` rather than using `@Value`.

## Multi-tenancy

| Piece | Where |
|---|---|
| Tenant registry + admin API (`/api/admin/tenants`) | `tenant/Tenant`, `TenantAdminController`, `V1__create_tenants.sql` |
| Which tenant a request belongs to | `tenant/TenantFilter` reads the signed token's `tenant_id` → `TenantContext` (+ `tenantId` in logs) |
| Telling Postgres | `tenant/TenantAwareTransactionManager`: `set_config('app.current_tenant', id, true)` at every `BEGIN` |
| Enforcement | Postgres RLS: `V2__row_level_security_support.sql`, `enable_tenant_isolation('<table>')` |
| Tenant-owned entities | extend `tenant/TenantScopedEntity` (fills `tenant_id` on insert) |

Rules:
- A new tenant-owned table follows the template in `src/main/resources/db/migration/README.md`.
- Set the tenant **before** a transaction starts. Background jobs use `TenantContext.runAs(tenantId, ...)`.
- Tenant-scoped repositories are annotated `@Transactional(readOnly = true)`, or custom query methods see no rows.
- Without a tenant, tenant-scoped tables look empty and inserts fail: isolation fails closed.
- Tests connect as `tenantdesk_app` (no superuser, no `BYPASSRLS`), exactly like production;
  `TenantIsolationTest` proves raw SQL can't cross tenants.

## Authentication and roles

Stateless JWT bearer tokens (HS256), issued by this app. Passwords are BCrypt-hashed.

| Who | How they get a token | Can use |
|---|---|---|
| Platform admin (you, the operator) | `POST /api/auth/platform/login` with credentials from config | `/api/admin/**`, actuator |
| Tenant `ADMIN` | `POST /api/signup` (creates the company) or `POST /api/auth/login` | everything in their tenant, manage users |
| Tenant `AGENT` | `POST /api/auth/login` | list/view users, work on all tickets |
| Tenant `CUSTOMER` | `POST /api/auth/login` | `/api/me`, their own tickets and public replies |

- The token carries `sub` (user id), `tenant_id` and `roles`; it expires after 15 minutes (8 hours locally).
- The tenant comes only from the token. An `X-Tenant-Id` header is optional and must match it (`403 TENANT_MISMATCH`).
- Suspending a tenant blocks its existing tokens immediately; a role change or disabled user applies at the next login.
- All login failures return the same `401 INVALID_CREDENTIALS`.
- URL rules live in `security/SecurityConfig`; per-endpoint role checks use `@PreAuthorize`.

Try it locally (platform admin: `admin` / `local-admin-password`):
```bash
# a company signs up and gets a token for its admin
curl -s -X POST localhost:8080/api/signup -H 'Content-Type: application/json' \
     -d '{"companyName":"Acme","slug":"acme","adminName":"Asha","email":"asha@acme.test","password":"correct-horse-battery"}'

# later sign-ins
curl -s -X POST localhost:8080/api/auth/login -H 'Content-Type: application/json' \
     -d '{"tenant":"acme","email":"asha@acme.test","password":"correct-horse-battery"}'

curl -s localhost:8080/api/me -H "Authorization: Bearer <accessToken>"
```

## Tickets

Tickets are addressed by their per-company number: `/api/tickets/42` is ticket #42 of the caller's company.

| Endpoint | Who | Notes |
|---|---|---|
| `POST /api/tickets` | everyone | customers open for themselves; staff may pass `requesterId` |
| `GET /api/tickets` | everyone | customers only see their own. Filters: `status`, `priority` (repeatable), `assignee=me\|none\|<id>`, `requesterId`, `q` (subject search). Sort: `number`, `createdAt`, `updatedAt` |
| `GET /api/tickets/{n}` | everyone | another customer's ticket → 404 |
| `PATCH /api/tickets/{n}` | staff | `subject`, `description`, `status`, `priority`; optional `version` → 409 if stale |
| `PUT /api/tickets/{n}/assignee` | staff | `{"assigneeId": "<agent or admin>"}` or `null` to unassign |
| `DELETE /api/tickets/{n}` | admin | comments are deleted too; audit history stays |
| `GET/POST /api/tickets/{n}/comments` | everyone | `internal: true` = staff-only note, never shown to customers |
| `GET /api/tickets/{n}/history` | staff | audit trail of the ticket |
| `GET /api/audit-events` | admin | whole company's audit log; filters `entityType`, `entityId`, `actorId` |

Status lifecycle: `OPEN ⇄ PENDING ⇄ RESOLVED → CLOSED` (final). A customer reply to a RESOLVED ticket reopens it.

Design notes:
- **Numbers** come from a per-tenant counter row (`ticket_counters`) locked during the insert: no duplicates under
  concurrency, no gaps on rollback, companies don't block each other (`TicketNumberAllocatorTest`).
- **Cross-tenant references are impossible in the database**: foreign keys include `tenant_id`
  (`(tenant_id, assignee_id) → users (tenant_id, id)`), because Postgres checks plain FKs without RLS.
- **Audit log** (`audit_events`) is written in the same transaction as the change, one row per changed field,
  and is append-only: the app's DB role can't UPDATE or DELETE it.
- A disabled user's token stops working for ticket operations immediately (the user is reloaded per request).

## Plans, caching and rate limits

Every tenant has a plan, `FREE` (default) or `PRO`. A platform admin changes it with
`PUT /api/admin/tenants/{id}/plan {"plan": "PRO"}`, and the change applies from the tenant's next request.

| Limit | Default | Key (Redis) |
|---|---|---|
| FREE tenant, all users together | 60 req/min | `tenantdesk:rl:tenant:<id>:60` |
| PRO tenant | 600 req/min | `tenantdesk:rl:tenant:<id>:600` |
| `POST /api/auth/login`, `/api/auth/platform/login`, `/api/signup` | 10 req/min per client IP | `tenantdesk:rl:auth-ip:<ip>:10` |

- Token buckets (Bucket4j) are stored in Redis, so all pods share one count. Bursts are allowed up to the limit,
  then tokens refill steadily. Idle buckets expire on their own.
- Limited responses carry `X-RateLimit-Limit` and `X-RateLimit-Remaining`. A rejected request gets
  `429` with `code: RATE_LIMITED` and `Retry-After: <seconds>`.
- Health checks and platform-admin endpoints aren't limited.
- Configure with `tenantdesk.rate-limit.*`. `enabled: false` removes the filter entirely, and the test profile
  does this; `RateLimitApiTest` turns it on with tiny limits.
- **Fail-open**: if Redis is unreachable the request is allowed and a warning is logged.

The tenant lookup done on every request is cached in Redis (`tenantdesk:cache:tenants::<id>`, JSON, 5-minute TTL).
Suspend, activate and plan changes evict the entry after commit, so all pods see them immediately. If Redis is
down, the cache falls back to the database.

## Tests

`./mvnw test` needs Docker. All test classes share **one** Postgres and **one** Redis container, started once
per run (`TestcontainersConfiguration`). At most 4 Spring contexts are kept alive (`src/test/resources/spring.properties`),
which keeps memory in check. Tests never assume an empty database: each creates its own uniquely named tenants.

## Observability

| Signal | Where |
|---|---|
| Health | `/actuator/health/liveness` and `/readiness` (actuator port). `/livez` and `/readyz` on the API port, for the ALB. Readiness checks the database only, not Redis, because Redis failures fail open. |
| Metrics | `/actuator/prometheus`: HTTP latency histograms (p95/p99), JVM, Hikari, cache, plus `tenantdesk_auth_logins_total`, `tenantdesk_tickets_opened_total`, `tenantdesk_ratelimit_rejected_total` and `tenantdesk_ratelimit_unavailable_total`. Every series carries `application="tenantdesk"`. |
| Traces | Micrometer Tracing + OpenTelemetry. W3C `traceparent` is propagated. Spans are exported only when `OTEL_EXPORTER_OTLP_ENDPOINT` is set. Sampling defaults to 10% (100% locally); change it with `TRACING_SAMPLING_PROBABILITY`. |
| Logs | Every line carries `[traceId,requestId,tenantId]`. In prod they're ECS JSON for CloudWatch / Fluent Bit. |

- **Actuator port.** In Kubernetes the actuator runs on port **8081** (`MANAGEMENT_SERVER_PORT`). The Service and
  Ingress only expose 8080, so metrics are never reachable from the internet. On that internal port
  `/actuator/prometheus` needs no token, so Prometheus can scrape it. Everywhere else, and for every other actuator
  endpoint, a platform-admin token is required.
- **No tenant id labels on metrics.** One series per tenant wouldn't scale. Per-tenant analysis goes through the
  logs, which carry the tenant id, or the database.
- **API docs.** `/v3/api-docs` and `/swagger-ui.html` are public in local and kind. They're off in prod unless
  `SPRINGDOC_ENABLED=true`.

## Running on Kubernetes locally (kind)

Prerequisites: Docker, [kind](https://kind.sigs.k8s.io), kubectl and helm (`winget install Kubernetes.kind Helm.Helm`).

```powershell
.\deploy\kind\up.ps1      # or deploy/kind/up.sh. Re-run after code changes.
.\deploy\kind\down.ps1    # delete the cluster
```

The script:
1. Creates a one-node kind cluster that maps NodePort 30080 to `localhost:8080`.
2. Builds the image and loads it into the cluster.
3. Starts Postgres (using the same `init.sql`) and Redis in the cluster.
4. Installs the chart with `values-kind.yaml`: 2 replicas, credentials from the `tenantdesk-kind` Secret instead of
   Secrets Manager, no ALB and no HPA.

Then:

```bash
curl localhost:8080/readyz
kubectl port-forward deploy/tenantdesk-tenantdesk 8081   # then http://localhost:8081/actuator/prometheus
```

## Container image

`docker build -t tenantdesk .` produces a multi-stage, layered image:
- **Runtime:** Temurin 21 JRE, running as non-root UID 10001. The UID is numeric so Kubernetes `runAsNonRoot` can verify it.
- **Filesystem:** the root filesystem can be read-only; `/tmp` is an emptyDir.
- **Memory:** the heap is set to 75% of the container's memory limit, and the JVM exits on out-of-memory so Kubernetes restarts it.

## Deploying (once infra exists)

```bash
docker build -t <ecr-repo>/tenantdesk:<tag> . && docker push <ecr-repo>/tenantdesk:<tag>
helm upgrade --install tenantdesk deploy/helm/tenantdesk \
  -f deploy/helm/tenantdesk/values-dev.yaml --set image.tag=<tag>
```

Cluster add-ons the chart depends on: AWS Load Balancer Controller, metrics-server (for the HPA), and optionally
external-dns and kube-prometheus-stack. For the last one, set `metrics.serviceMonitor.enabled=true`.

## Roadmap

1. Tenant table and tenant resolution (header → later JWT claim / subdomain)
2. RLS policies plus a `SET LOCAL app.current_tenant` hook on each transaction
3. Authentication (Spring Security + JWT / Cognito)
4. Tickets, comments, users
5. ~~Per-tenant rate limiting (Bucket4j + Redis), plan-based limits, Redis caching~~ (done)
6. ~~Observability, OpenAPI, Docker image, Helm on kind~~ (done)
7. Terraform for the AWS infrastructure
8. CI/CD (build → ECR → helm upgrade) and load testing
