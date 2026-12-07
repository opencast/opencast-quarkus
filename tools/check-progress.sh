#!/usr/bin/env bash
# Guard against drifting progress documents (AGENTS.md, "Merging a session"). Called by .githooks/pre-commit and
# .githooks/pre-merge-commit. On a `phase-*` branch, a commit that changes skeleton/pom.xml (a module enters or leaves the
# reactor, which is what a merge of a session branch does) must leave the ledger consistent with the reactor
# (tools/check-ledger.py) and must update README.md ("Where we are"). Emergency exit: git commit --no-verify.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

branch="$(git branch --show-current)"
case "$branch" in phase-*) ;; *) exit 0 ;; esac   # session branches and docs branches are not checked

staged="$(git diff --cached --name-only)"
echo "$staged" | grep -qx 'skeleton/pom.xml' || exit 0

status=0
if ! python3 -I tools/check-ledger.py >/dev/null; then
  echo "progress check: the ledger does not match the reactor of skeleton/pom.xml." >&2
  echo "  run: python3 -I tools/check-ledger.py --write   (then add the ledger file to this commit)" >&2
  status=1
fi
if ! echo "$staged" | grep -qx 'README.md'; then
  echo "progress check: update \"Where we are\" in README.md (phase, layers, verified numbers, date) and add it to this commit." >&2
  status=1
fi
if [ "$status" -ne 0 ]; then
  echo "(merge a session with: git merge --no-ff --no-commit <branch>, fix the above, then git commit; see AGENTS.md)" >&2
fi
exit "$status"
