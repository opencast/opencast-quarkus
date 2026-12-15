#!/usr/bin/env bash

cd "$(dirname "${BASH_SOURCE[0]}")" || exit

mvnw="$(git rev-parse --show-toplevel)/mvnw"

for archetypeproject in *-archetype; do
  pushd "$archetypeproject" || exit
  "$mvnw" clean install
  popd || exit
done
