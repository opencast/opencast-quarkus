#!/usr/bin/env bash
# Checks a running two-node setup (scripts/run-two-nodes.sh -d): both hosts online, the registry endpoints answer in both
# formats, an inspect job and an enrich job go from the admin node to the worker over mTLS and finish, the job is
# readable through the registry's own endpoint, and /internal/** refuses callers without a node certificate.
# Needs ffmpeg on the PATH. Environment: OC_RUN_DIR as for run-two-nodes.sh, ADMIN_PORT, WORKER_PORT.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
run="${OC_RUN_DIR:-$(dirname "$here")/target/two-nodes}"
C="$run/certs/default"
A="https://localhost:${ADMIN_PORT:-8443}"
W="https://localhost:${WORKER_PORT:-8444}"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

oc()  { curl -sS --cacert "$C/ca.crt" "$@"; }
ocn() { curl -sS --cacert "$C/ca.crt" --cert "$C/admin.crt" --key "$C/admin.key" "$@"; }
fail=0
check() { # name, condition result (0 = ok), detail
  if [ "$2" -eq 0 ]; then echo "ok    $1"; else echo "FAIL  $1  ${3:-}"; fail=1; fi
}
has() { grep -q -- "$1" "$2"; }

wait_finished() { # job id -> prints the job xml of the finished job
  for _ in $(seq 1 60); do
    oc "$A/dev/job/$1" > "$tmp/job-$1.xml"
    if has 'status="FINISHED"' "$tmp/job-$1.xml" || has 'status="FAILED"' "$tmp/job-$1.xml"; then return 0; fi
    sleep 0.5
  done
  return 1
}

oc "$A/services/services.json" > "$tmp/services.json"
check "services.json lists the worker's inspection service" "$(has '"path":"/inspection"' "$tmp/services.json"; echo $?)"
oc "$A/services/services.xml" > "$tmp/services.xml"
check "services.xml answers" "$(has 'serviceregistry.opencastproject.org' "$tmp/services.xml"; echo $?)"
ocn "$A/internal/services/hosts.json" > "$tmp/hosts.json"
check "hosts.json: admin and worker online" "$([ "$(grep -o '"online":true' "$tmp/hosts.json" | wc -l)" -ge 2 ]; echo $?)"
ocn "$A/internal/services/statistics.json" > "$tmp/statistics.json"
check "statistics.json answers" "$(has 'statistics' "$tmp/statistics.json"; echo $?)"

code="$(curl -sS -o /dev/null -w '%{http_code}' --cacert "$C/ca.crt" "$W/internal/inspection/dispatch" || true)"
check "worker /internal without certificate is refused (got $code)" "$([ "$code" = 401 ] || [ "$code" = 403 ]; echo $?)"

ffmpeg -v error -y -f lavfi -i testsrc=duration=3:size=640x360:rate=25 -f lavfi -i sine=duration=3 -shortest \
  -c:v libx264 -pix_fmt yuv420p -c:a aac "$tmp/demo.mp4"
mp="check-$$"
URI="$(ocn -F "file=@$tmp/demo.mp4;filename=demo.mp4" "$A/internal/files/mediapackage/$mp/track")"
check "upload to the file repository returns a URL" "$([[ "$URI" == https://*demo.mp4 ]]; echo $?)" "$URI"
code="$(curl -sS -o /dev/null -w '%{http_code}' --cacert "$C/ca.crt" "$URI" || true)"
check "uploaded file is downloadable without credentials (got $code)" "$([ "$code" = 200 ]; echo $?)"

oc "$A/dev/inspect?uri=$URI" > "$tmp/submit.xml"
id="$(grep -o ' id="[0-9]*"' "$tmp/submit.xml" | head -1 | grep -o '[0-9]*')"
check "inspect job submitted (id $id)" "$([ -n "$id" ]; echo $?)"
wait_finished "$id" || true
check "inspect job finished" "$(has 'status="FINISHED"' "$tmp/job-$id.xml"; echo $?)"
check "inspect job ran on the worker" "$(has "<processingHost>$W</processingHost>" "$tmp/job-$id.xml"; echo $?)"
check "inspect payload has the track metadata" "$(has 'resolution&gt;640x360' "$tmp/job-$id.xml"; echo $?)"
ocn "$A/internal/services/job/$id.xml" > "$tmp/registry-job.xml"
check "job readable through the registry endpoint" "$(has 'status="FINISHED"' "$tmp/registry-job.xml"; echo $?)"

# Quarkus defaults (10 MB body, 2 KB form attribute) must not apply: recordings are big
head -c 30000000 /dev/zero > "$tmp/big.bin"
BIG="$(ocn -F "file=@$tmp/big.bin;filename=big.bin" "$A/internal/files/mediapackage/$mp/big" || true)"
check "30 MB upload is accepted" "$([[ "$BIG" == https://*big.bin ]]; echo $?)" "$BIG"
size="$(curl -sS -o /dev/null -w '%{size_download}' --cacert "$C/ca.crt" "$BIG" || true)"
check "30 MB file downloads in full (got $size bytes)" "$([ "$size" = 30000000 ]; echo $?)"

# incident texts come from incident-l10n/*.properties found on the class path of the packaged node
code="org.opencastproject.system.unhandled-exception"
inc="$(curl -sS -o "$tmp/incident.xml" -w '%{http_code}' --cacert "$C/ca.crt" "$A/incidents" \
  --data-urlencode "job@$tmp/registry-job.xml" --data-urlencode "date=2026-01-01T00:00:00Z" \
  --data-urlencode "code=$code" --data-urlencode "severity=FAILURE" || true)"
check "incident created (got $inc)" "$([ "$inc" = 201 ]; echo $?)"
iid="$(sed -n 's|.*<id>\([0-9]*\)</id>.*|\1|p' "$tmp/incident.xml" | head -1)"
oc "$A/incidents/localization/$iid?locale=de" > "$tmp/l10n.json"
check "incident title is localized from the class path (de)" "$(has 'Unbehandelter Fehler' "$tmp/l10n.json"; echo $?)" "$(cat "$tmp/l10n.json")"

oc "$A/dev/enrich?uri=$URI&override=true" > "$tmp/submit-enrich.xml"
eid="$(grep -o ' id="[0-9]*"' "$tmp/submit-enrich.xml" | head -1 | grep -o '[0-9]*')"
check "enrich job submitted (id $eid)" "$([ -n "$eid" ]; echo $?)"
wait_finished "$eid" || true
check "enrich job finished" "$(has 'status="FINISHED"' "$tmp/job-$eid.xml"; echo $?)"
check "enrich payload has the track metadata" "$(has 'resolution&gt;640x360' "$tmp/job-$eid.xml"; echo $?)"

if [ "$fail" -eq 0 ]; then echo "ALL CHECKS PASSED"; else echo "SOME CHECKS FAILED"; exit 1; fi
