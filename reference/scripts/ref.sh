#!/usr/bin/env bash
# Control script for the reference system.  Usage: ref.sh {image|up|up-jacoco|down|reset|health|smoke|logs}
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
. "$here/versions.env"
ov=(); [ -n "${REF_OVERLAY:-}" ] && ov=(-f "$here/$REF_OVERLAY")   # optional extra compose file, e.g. compose.no-osearch-port.yml
dc() { docker compose -p opencast-ref -f "$here/compose.yml" ${ov[@]+"${ov[@]}"} "$@"; }
dcj() { fetch_agent; docker compose -p opencast-ref -f "$here/compose.yml" -f "$here/compose.jacoco.yml" ${ov[@]+"${ov[@]}"} "$@"; }
fetch_agent() { mkdir -p "$here/work/jacoco"; chmod 777 "$here/work/jacoco"; [ -f "$here/work/jacoco/jacocoagent.jar" ] || { t="$(mktemp -d)"; curl -sfL -o "$t/a.jar" "https://repo1.maven.org/maven2/org/jacoco/org.jacoco.agent/$JACOCO_VERSION/org.jacoco.agent-$JACOCO_VERSION-runtime.jar" && mv "$t/a.jar" "$here/work/jacoco/jacocoagent.jar"; }; }
wait_health() { for _ in $(seq 1 120); do "$here/scripts/health.sh" >/dev/null 2>&1 && return 0; sleep 5; done; echo "timeout waiting for Opencast" >&2; return 1; }
case "${1:-}" in
  image)     "$here/scripts/image.sh" ; dc build opensearch ;;
  up)        dc up -d --force-recreate; wait_health ;;
  up-jacoco) dcj up -d --force-recreate; wait_health ;;
  down)      dc down --timeout 30 --volumes ;;   # jacoco.exec is flushed on a clean stop
  reset)     "$0" down; "$0" up ;;
  health)    "$here/scripts/health.sh" ;;
  smoke)     "$here/scripts/smoke.sh" ;;
  logs)      dc logs -f opencast ;;
  *) echo "usage: $0 {image|up|up-jacoco|down|reset|health|smoke|logs}" >&2; exit 1 ;;
esac
