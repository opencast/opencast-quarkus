#!/bin/sh
# usage: corpus-src/try.sh <module> [scenario-name ...]
# Rebuild one corpus-src module, then run the named scenarios (default: every scenario in corpus/) with `oc-harness run` and print only errors.
cd "$(dirname "$0")/.." || exit 1
module="$1"; shift
python3 -I corpus-src/build.py "$module" || exit 1
if [ $# -eq 0 ]; then set -- $(ls corpus/*/*.json | sed 's|.*/||; s|\.json$||'); fi
for n in "$@"; do
  ./oc-harness run "$(ls corpus/*/"$n".json)" 2>&1 >/dev/null | grep -A4 "^ERROR"
done
exit 0
