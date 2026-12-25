#!/usr/bin/env bash
# Builds the image and deploys TenantDesk with its Helm chart to a local kind cluster.
# Requires: Docker, kind, kubectl, helm.   Usage (from anywhere):  deploy/kind/up.sh
# Re-run after code changes: the image is rebuilt, reloaded and the pods restarted.
set -euo pipefail
CLUSTER=tenantdesk
IMAGE=tenantdesk:dev
cd "$(dirname "$0")/../.."

for tool in docker kind kubectl helm; do
  command -v "$tool" >/dev/null || { echo "$tool is not installed or not on PATH" >&2; exit 1; }
done

step() { echo -e "\033[36m==> $*\033[0m"; }

if ! kind get clusters | grep -qx "$CLUSTER"; then
  step "Create kind cluster"
  kind create cluster --config deploy/kind/kind-config.yaml --wait 120s
fi
kubectl config use-context "kind-$CLUSTER"

step "Build image $IMAGE";        docker build -t "$IMAGE" .
step "Load image into kind";      kind load docker-image "$IMAGE" --name "$CLUSTER"

step "Postgres, Redis, secret"
kubectl create configmap postgres-init --from-file=01-init.sql=docker/postgres/init.sql \
  --dry-run=client -o yaml | kubectl apply -f -
kubectl apply -f deploy/kind/dependencies.yaml
kubectl rollout status statefulset/postgres --timeout=180s
kubectl rollout status deployment/redis --timeout=120s

step "Helm install/upgrade"
helm upgrade --install tenantdesk deploy/helm/tenantdesk -f deploy/helm/tenantdesk/values-kind.yaml \
  --set-string podAnnotations.rollme="$(date -u +%Y-%m-%dT%H:%M:%SZ)" --wait --timeout 5m

step "Smoke test"
curl -fsS http://localhost:8080/readyz && echo
cat <<'EOF'

TenantDesk is running on kind:
  API         http://localhost:8080/api/...
  Swagger UI  http://localhost:8080/swagger-ui.html
  Metrics     kubectl port-forward deploy/tenantdesk-tenantdesk 8081  ->  http://localhost:8081/actuator/prometheus
  Logs        kubectl logs -l app.kubernetes.io/name=tenantdesk -f
  Tear down   deploy/kind/down.sh
EOF
