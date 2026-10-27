#!/usr/bin/env bash
# Records the L1 golden files of `inspection-service-ffmpeg` from the REFERENCE build's classes (ADR-0009, harness/docs/l1-golden.md).
#
# It compiles the suites in src/test/java/org/opencastproject/golden (the same sources the replay test uses) against the
# opencast-common jar that was taken from the reference image (reference/work/jacoco/classes, see reference/README.md)
# and the library versions pinned in opencast/pom.xml, runs the recorder and writes
# src/test/resources/golden/l1/<suite>.json. Re-run only when the reference pin (reference/versions.env) or the cases
# (<suite>.cases.json) change; commit the result.
#
# usage: golden/record.sh [suite ...]        (from anywhere)
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
module="$(dirname "$here")"
repo="$(cd "$module/../../.." && pwd)"
m2="${M2_REPO:-$HOME/.m2/repository}"
# REF_CLASSES: directory with the reference build's jars (reference/work/jacoco/classes), which is git-ignored and
# therefore only exists in the main checkout; set it when running from a worktree.
ref_classes="${REF_CLASSES:-$repo/reference/work/jacoco/classes}"
ref_jar=""
for a in inspection-service-ffmpeg inspection-service-api common workspace-api; do
  j="$ref_classes/opencast-$a/22-SNAPSHOT/opencast-$a-22-SNAPSHOT.jar"
  [ -f "$j" ] || { echo "reference jar not found: $j (run reference/scripts/jacoco-report.sh or set REF_CLASSES)" >&2; exit 1; }
  ref_jar="${ref_jar:+$ref_jar:}$j"
done
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

jar() { # group-path artifact version -> path
  local p="$m2/$1/$2/$3/$2-$3.jar"
  [ -f "$p" ] || { echo "missing $p (versions are pinned in opencast/pom.xml)" >&2; exit 1; }
  echo "$p"
}

# The libraries of the reference runtime that the recorded classes touch (versions as in opencast/pom.xml).
cp="$ref_jar"
while read -r group artifact version; do
  cp="$cp:$(jar "$group" "$artifact" "$version")"
done <<'LIBS'
jakarta/xml/bind jakarta.xml.bind-api 2.3.3
jakarta/activation jakarta.activation-api 1.2.1
org/glassfish/jaxb jaxb-runtime 2.3.3
org/glassfish/jaxb jaxb-core 2.3.0.1
org/glassfish/jaxb txw2 2.3.3
com/sun/istack istack-commons-runtime 3.0.10
org/jvnet/staxex stax-ex 1.8.3
org/codehaus/jettison jettison 1.5.7
org/slf4j slf4j-api 2.0.16
commons-io commons-io 2.22.0
commons-codec commons-codec 1.22.1
org/apache/commons commons-lang3 3.20.0
joda-time joda-time 2.14.0
com/googlecode/json-simple json-simple 1.1.1
com/google/guava guava 33.3.1-jre
org/apache/httpcomponents httpclient 4.5.14
org/apache/httpcomponents httpcore 4.4.16
com/google/code/gson gson 2.13.2
org/osgi osgi.core 8.0.0
org/osgi org.osgi.service.component 1.5.1
org/osgi org.osgi.service.cm 1.6.1
LIBS

mkdir -p "$work/out"
src="$module/src/test/java/org/opencastproject/golden"
javac -nowarn -proc:none -d "$work/out" -cp "$cp" "$src/L1.java" "$src/Suites.java" "$src/Recorder.java"

OC_COMMIT="$(grep '^OC_COMMIT=' "$repo/reference/versions.env" | cut -d= -f2)" \
  java -cp "$work/out:$cp" org.opencastproject.golden.Recorder \
  "$module/src/test/resources" "$module/src/test/resources/golden/l1" "$@"
