#!/usr/bin/env bash
# Deploys the stack of docker-compose.prod.yml with the images tagged $TAG, checks that it answers and, when it
# does not, goes back to the last tag that worked. Runs on the VM, from the self-hosted runner (see docs/deployment.md).
#
# Needs in the environment: TAG, POSTGRES_PASSWORD, PEDALPOINT_JWT_SECRET, GRAFANA_ADMIN_PASSWORD (optional: PEDALPOINT_ADMIN_EMAIL,
# PEDALPOINT_ADMIN_PASSWORD, REGISTRY, FRONTEND_PORT, STATE_DIR). For tests of this script on a development machine:
# SKIP_PULL=1 uses the local images and SKIP_PRUNE=1 keeps the unused images.
set -euo pipefail

cd "$(dirname "$0")/../.."
: "${TAG:?set TAG to the image tag to deploy}"

STATE_DIR="${STATE_DIR:-$HOME/.pedalpoint}"
LAST_GOOD_FILE="$STATE_DIR/last-good-tag"
PORT="${FRONTEND_PORT:-80}"
mkdir -p "$STATE_DIR"

compose() {
  docker compose -f docker-compose.prod.yml "$@"
}

# no "set -e" inside this function when it is called from an "if": every step is chained explicitly
deploy() {
  export TAG="$1"
  echo "==> Deploying tag $TAG"
  if [ "${SKIP_PULL:-0}" != "1" ]; then
    compose pull || return 1
  fi
  compose up -d --remove-orphans
}

# the web UI answers, the API behind it returns the hubs (the backend has started and Flyway has run) and the API
# documentation is reachable through Nginx (PDP-54)
smoke_test() {
  echo "==> Smoke test on port $PORT"
  curl -fsS --max-time 10 --retry 40 --retry-delay 3 --retry-connrefused "http://localhost:${PORT}/" > /dev/null &&
    curl -fsS --max-time 10 --retry 40 --retry-delay 3 --retry-connrefused "http://localhost:${PORT}/api/hubs" > /dev/null &&
    curl -fsS --max-time 10 "http://localhost:${PORT}/v3/api-docs" > /dev/null &&
    curl -fsS --max-time 10 "http://localhost:${PORT}/swagger-ui/index.html" > /dev/null
}

# Grafana answers through Nginx (PDP-464). Only a warning: the application is what the deployment is judged by, and
# a monitoring tool that is slow to start must not roll the application back.
check_grafana() {
  if curl -fsS --max-time 10 --retry 20 --retry-delay 3 --retry-connrefused "http://localhost:${PORT}/grafana/api/health" > /dev/null; then
    echo "==> Grafana answers"
  else
    echo "!! Grafana does not answer at /grafana/ (the application is not affected)" >&2
  fi
}

if deploy "$TAG" && smoke_test; then
  check_grafana
  echo "$TAG" > "$LAST_GOOD_FILE"
  # the VM disk is small: drop the images of old deployments (the running ones are never removed)
  if [ "${SKIP_PRUNE:-0}" != "1" ]; then
    docker image prune -af --filter "until=72h" > /dev/null
  fi
  compose ps
  echo "==> Deployment of $TAG succeeded"
  exit 0
fi

echo "!! Deployment of $TAG failed" >&2
compose logs --tail 40 backend >&2 || true
if [ -s "$LAST_GOOD_FILE" ] && [ "$(cat "$LAST_GOOD_FILE")" != "$TAG" ]; then
  PREVIOUS="$(cat "$LAST_GOOD_FILE")"
  echo "==> Rolling back to $PREVIOUS" >&2
  deploy "$PREVIOUS"
  smoke_test || echo "!! The rollback does not answer either" >&2
fi
exit 1
