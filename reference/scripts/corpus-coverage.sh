#!/usr/bin/env bash
# Run the harness corpus against a fresh JaCoCo-instrumented reference and produce the external-contract coverage report (task P0-6).
#   corpus-coverage.sh [replay|record] [extra oc-harness args...]
# 1. removes work/jacoco/jacoco.exec (the agent appends, stale data would be mixed in)
# 2. ref.sh up-jacoco (clean system; REF_OVERLAY=compose.no-osearch-port.yml if host port 9200 is taken)
# 3. oc-harness <mode> corpus   (default: replay, which also checks determinism on a fresh system)
# 4. ref.sh down (flushes the exec file), jacoco-report.sh, tools/uncovered-report.py -> harness/corpus/COVERAGE.md
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
mode="${1:-replay}"; shift || true
rm -f "$here/work/jacoco/jacoco.exec"
"$here/scripts/ref.sh" up-jacoco
status=0
(cd "$here/../harness" && ./oc-harness "$mode" corpus --target "${OC_URL:-http://localhost:8080}" --report-md "reports/jacoco-$mode.md" "$@") || status=$?
"$here/scripts/ref.sh" down
"$here/scripts/jacoco-report.sh"
python3 -I "$here/../harness/tools/uncovered-report.py" --run-info "Corpus run: oc-harness $mode on a fresh reference (exit status $status), $(date -u +%Y-%m-%d)."
exit $status
