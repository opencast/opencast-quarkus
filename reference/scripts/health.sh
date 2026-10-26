#!/usr/bin/env bash
# Exit 0 when the reference answers as an authenticated admin.
set -euo pipefail
curl -sf -u admin:opencast "${OC_URL:-http://127.0.0.1:8080}/info/me.json" >/dev/null && echo "healthy"
