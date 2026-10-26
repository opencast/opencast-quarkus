#!/usr/bin/env bash
# Build the reference allinone image with the upstream opencast-docker recipe, from the pinned Opencast commit
# (cloned inside the build, submodules at the pinned commits). Native platform, no pushing.
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
. "$here/versions.env"
up="$here/work/docker-upstream"
if [ ! -d "$up/.git" ]; then mkdir -p "$here/work"; git clone -q "$DOCKER_REPO" "$up"; fi
git -C "$up" fetch -q origin && git -C "$up" checkout -q "$DOCKER_COMMIT"
case "$(uname -m)" in arm64|aarch64) platform=linux/arm64;; *) platform=linux/amd64;; esac
make -C "$up" build-allinone \
  OPENCAST_VERSION="$OC_COMMIT" \
  IMAGE_REGISTRY="${IMAGE%%/*}" IMAGE_TAGS="ref" \
  DOCKER_BUILDX_PLATFORM="$platform"
docker tag "${IMAGE%%/*}/allinone:ref" "$IMAGE" 2>/dev/null || true
