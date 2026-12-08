#!/usr/bin/env bash
# The one place that knows where the old Opencast is and which version it must be (OC_REPO and OC_COMMIT in
# reference/versions.env). The checkout is old-opencast/ of the main checkout of this repository (git-ignored, read-only:
# nobody edits it); a worktree shares the one of the main checkout.
#
#   tools/fetch-opencast.sh          fetches the pinned commit into old-opencast/ (one commit, no history), or repairs a
#                                    checkout that is at another one; running it again changes nothing
#   tools/fetch-opencast.sh --path   checks the checkout and prints its path; fails with a message that says what to do
#                                    if it is missing or at another commit. Never downloads. The Python tools use this
#                                    (tools/oldopencast.py).
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
root="$(dirname "$here")"
. "$root/reference/versions.env"

# the main checkout: a worktree of this repository shares the old-opencast/ of the main one
common="$(git -C "$root" rev-parse --path-format=absolute --git-common-dir 2>/dev/null || true)"
case "$common" in */.git) main="$(dirname "$common")" ;; *) main="$root" ;; esac
dir="$main/old-opencast"

head_of() { git -C "$1" rev-parse HEAD 2>/dev/null || true; }

if [ "${1:-}" = "--path" ]; then
  [ -d "$dir" ] || { echo "The old Opencast checkout is missing (expected at $dir). Run tools/fetch-opencast.sh" >&2; exit 1; }
  head="$(head_of "$dir")"
  [ "$head" = "$OC_COMMIT" ] || {
    echo "The old Opencast checkout $dir is at ${head:-unknown}, the project pins $OC_COMMIT. Run tools/fetch-opencast.sh" >&2
    exit 1
  }
  echo "$dir"
  exit 0
fi

if [ -L "$dir" ]; then   # someone linked an existing checkout: never modify it, only check it
  if [ "$(head_of "$dir")" = "$OC_COMMIT" ]; then echo "old-opencast/ is a link and is at $OC_COMMIT"; exit 0; fi
  echo "old-opencast/ is a link to a checkout that is not at $OC_COMMIT ($(head_of "$dir")); check out that commit there or remove the link and run this again" >&2
  exit 1
fi

if [ ! -d "$dir/.git" ]; then
  mkdir -p "$dir"
  git -C "$dir" init -q
  git -C "$dir" remote add origin "$OC_REPO"
fi
if [ "$(head_of "$dir")" = "$OC_COMMIT" ]; then echo "old-opencast/ is at $OC_COMMIT"; exit 0; fi

echo "fetching $OC_COMMIT from $OC_REPO into $dir (one commit, no history) ..."
git -C "$dir" fetch -q --depth 1 origin "$OC_COMMIT"
git -C "$dir" checkout -q --detach FETCH_HEAD
[ "$(head_of "$dir")" = "$OC_COMMIT" ] || { echo "old-opencast/ is not at $OC_COMMIT after the fetch" >&2; exit 1; }
echo "old-opencast/ is at $OC_COMMIT"
