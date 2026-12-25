#!/usr/bin/env bash
# Deletes the local kind cluster and everything in it (including the Postgres data).
set -euo pipefail
kind delete cluster --name tenantdesk
