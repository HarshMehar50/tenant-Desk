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
  common/      shared base classes, error handling
src/main/resources/
  application.yml          shared config
  application-local.yml    docker-compose backing services
  application-prod.yml     EKS + Secrets Manager
  db/migration/            Flyway SQL
docker/postgres/init.sql   creates the RLS-restricted app role locally
deploy/helm/tenantdesk/    Deployment, Service, ALB Ingress, HPA, PDB, ServiceAccount (IRSA)
infra/terraform/           VPC, EKS, RDS, ElastiCache, Secrets, Route 53, ACM (skeleton)
```

## Local development

Prerequisites: JDK 21, Docker Desktop.

```bash
docker compose up -d          # Postgres 17 + Redis 7
./mvnw spring-boot:run        # runs with the "local" profile
curl localhost:8080/actuator/health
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
- **Config**: add new settings to `config/TenantDeskProperties` rather than using `@Value`.

## Multi-tenancy

| Piece | Where |
|---|---|
| Tenant registry + admin API (`/api/admin/tenants`) | `tenant/Tenant`, `TenantAdminController`, `V1__create_tenants.sql` |
| Which tenant a request belongs to | `tenant/TenantFilter` reads `X-Tenant-Id` → `TenantContext` (+ `tenantId` in logs) |
| Telling Postgres | `tenant/TenantAwareTransactionManager`: `set_config('app.current_tenant', id, true)` at every `BEGIN` |
| Enforcement | Postgres RLS: `V2__row_level_security_support.sql`, `enable_tenant_isolation('<table>')` |
| Tenant-owned entities | extend `tenant/TenantScopedEntity` (fills `tenant_id` on insert) |

Rules:
- A new tenant-owned table follows the template in `src/main/resources/db/migration/README.md`.
- Set the tenant **before** a transaction starts. Background jobs use `TenantContext.runAs(tenantId, ...)`.
- Without a tenant, tenant-scoped tables look empty and inserts fail: isolation fails closed.
- Tests connect as `tenantdesk_app` (no superuser, no `BYPASSRLS`), exactly like production;
  `TenantIsolationTest` proves raw SQL can't cross tenants.

Try it locally:
```bash
curl -s -X POST localhost:8080/api/admin/tenants -H 'Content-Type: application/json' \
     -d '{"name":"Acme","slug":"acme"}'
curl -s localhost:8080/api/tenant -H 'X-Tenant-Id: <id from above>'
```

## Deploying (once infra exists)

```bash
docker build -t <ecr-repo>/tenantdesk:<tag> . && docker push <ecr-repo>/tenantdesk:<tag>
helm upgrade --install tenantdesk deploy/helm/tenantdesk \
  -f deploy/helm/tenantdesk/values-dev.yaml --set image.tag=<tag>
```

Cluster add-ons the chart depends on: AWS Load Balancer Controller, metrics-server (for the HPA), and optionally external-dns.

## Roadmap

1. Tenant table and tenant resolution (header → later JWT claim / subdomain)
2. RLS policies plus a `SET LOCAL app.current_tenant` hook on each transaction
3. Authentication (Spring Security + JWT / Cognito)
4. Tickets, comments, users
5. Per-tenant rate limiting (Bucket4j + Redis), plan-based limits
6. Terraform modules, then CI/CD (build → ECR → helm upgrade)
