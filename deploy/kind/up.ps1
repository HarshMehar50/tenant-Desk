# Builds the image and deploys TenantDesk with its Helm chart to a local kind cluster.
# Requires: Docker, kind, kubectl, helm.   Usage (from the repo root):  .\deploy\kind\up.ps1
# Re-run after code changes: the image is rebuilt, reloaded and the pods restarted.
$ErrorActionPreference = "Stop"
$Cluster = "tenantdesk"
$Image = "tenantdesk:dev"
$Root = Resolve-Path "$PSScriptRoot\..\.."
Set-Location $Root

function Invoke-Step([string]$Name, [scriptblock]$Command) {
    Write-Host "==> $Name" -ForegroundColor Cyan
    & $Command
    if ($LASTEXITCODE -ne 0) { throw "$Name failed (exit $LASTEXITCODE)" }
}

foreach ($tool in "docker", "kind", "kubectl", "helm") {
    if (-not (Get-Command $tool -ErrorAction SilentlyContinue)) { throw "$tool is not installed or not on PATH" }
}

if ((kind get clusters) -notcontains $Cluster) {
    Invoke-Step "Create kind cluster" { kind create cluster --config deploy/kind/kind-config.yaml --wait 120s }
}
Invoke-Step "Use kind context" { kubectl config use-context "kind-$Cluster" }

Invoke-Step "Build image $Image" { docker build -t $Image . }
Invoke-Step "Load image into kind" { kind load docker-image $Image --name $Cluster }

Invoke-Step "Postgres init script" {
    kubectl create configmap postgres-init --from-file=01-init.sql=docker/postgres/init.sql --dry-run=client -o yaml |
        kubectl apply -f -
}
Invoke-Step "Postgres, Redis, secret" { kubectl apply -f deploy/kind/dependencies.yaml }
Invoke-Step "Wait for Postgres" { kubectl rollout status statefulset/postgres --timeout=180s }
Invoke-Step "Wait for Redis" { kubectl rollout status deployment/redis --timeout=120s }

Invoke-Step "Helm install/upgrade" {
    helm upgrade --install tenantdesk deploy/helm/tenantdesk -f deploy/helm/tenantdesk/values-kind.yaml `
        --set-string podAnnotations.rollme="$(Get-Date -Format o)" --wait --timeout 5m
}

Write-Host "==> Smoke test" -ForegroundColor Cyan
$ready = Invoke-RestMethod http://localhost:8080/readyz
Write-Host "readyz: $($ready.status)"
Write-Host ""
Write-Host "TenantDesk is running on kind:" -ForegroundColor Green
Write-Host "  API         http://localhost:8080/api/..."
Write-Host "  Swagger UI  http://localhost:8080/swagger-ui.html"
Write-Host "  Metrics     kubectl port-forward deploy/tenantdesk-tenantdesk 8081  ->  http://localhost:8081/actuator/prometheus"
Write-Host "  Logs        kubectl logs -l app.kubernetes.io/name=tenantdesk -f"
Write-Host "  Tear down   .\deploy\kind\down.ps1"
