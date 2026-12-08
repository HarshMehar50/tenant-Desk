# Infrastructure plan. Each block below becomes a module (or a community module) as it is implemented.
#
#  1. network      - VPC, public subnets (ALB), private subnets (EKS nodes), isolated subnets (RDS, Redis)
#                    e.g. terraform-aws-modules/vpc/aws
#  2. eks          - EKS cluster + managed node group, OIDC/Pod Identity,
#                    AWS Load Balancer Controller, metrics-server (needed by the HPA), external-dns
#                    e.g. terraform-aws-modules/eks/aws
#  3. ecr          - container registry for the app image
#  4. rds          - PostgreSQL in private subnets, encrypted, master password managed in Secrets Manager
#                    e.g. terraform-aws-modules/rds/aws
#  5. elasticache  - Redis replication group, TLS in transit, auth token
#  6. secrets      - app DB credentials secret (tenantdesk/<env>/db) + IAM role for the app's service account
#  7. dns_tls      - Route 53 zone lookup, ACM certificate with DNS validation for api.<domain>
#
# Outputs from these feed the Helm values (DB_HOST, REDIS_HOST, certificate ARN, IAM role ARN).
