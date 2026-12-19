#!/usr/bin/env bash
# Build and deploy to the local kind cluster. Never touches other contexts.
set -euo pipefail
cd "$(dirname "$0")/.."

cluster=portfolio
kube=(kubectl --context "kind-$cluster")

if ! kind get clusters 2>/dev/null | grep -qx "$cluster"; then
  kind create cluster --name "$cluster" --wait 120s
fi

DOCKER_BUILDKIT=1 docker build -t rollstack:local .
kind load docker-image rollstack:local --name "$cluster"

"${kube[@]}" apply -k k8s
# The tag does not change between builds, so restart to pick up the new image.
"${kube[@]}" -n rollstack rollout restart deployment/rollstack
"${kube[@]}" -n rollstack rollout status deployment/rollstack --timeout=180s

echo "Open it with:"
echo "  kubectl --context kind-$cluster -n rollstack port-forward service/rollstack 8081:80"
