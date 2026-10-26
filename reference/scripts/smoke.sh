#!/usr/bin/env bash
# Ingest a small generated media file through addMediaPackage/fast and wait for the `fast` workflow to succeed.
set -euo pipefail
OC="${OC_URL:-http://127.0.0.1:8080}"; ID="smoke-$(date +%s)"; AUTH=(-u admin:opencast)
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
# Generated, so no network dependency: 5 s test pattern + tone.
ffmpeg -loglevel error -f lavfi -i testsrc=duration=5:size=320x240:rate=25 -f lavfi -i sine=duration=5 \
  -c:v libx264 -pix_fmt yuv420p -c:a aac -shortest "$tmp/smoke.mp4"
curl -sf "${AUTH[@]}" "$OC/ingest/addMediaPackage/fast" \
  -F flavor=presenter/source -F "BODY=@$tmp/smoke.mp4" -F title=Smoke -F "identifier=$ID" >/dev/null
echo "ingested $ID, waiting for workflow"
for _ in $(seq 1 60); do
  state="$(curl -sf "${AUTH[@]}" "$OC/api/events/$ID" | python3 -c 'import json,sys; print(json.load(sys.stdin)["processing_state"])' 2>/dev/null || echo UNKNOWN)"
  echo "  state: $state"
  case "$state" in SUCCEEDED) echo "SMOKE OK"; exit 0;; FAILED|STOPPED) echo "SMOKE FAILED"; exit 1;; esac
  sleep 5
done
echo "SMOKE TIMEOUT"; exit 1
