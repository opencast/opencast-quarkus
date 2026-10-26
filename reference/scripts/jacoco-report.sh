#!/usr/bin/env bash
# Turn work/jacoco/jacoco.exec (written by `ref.sh up-jacoco` ... `ref.sh down`) into a JaCoCo report and reduce it to the
# external-contract endpoints of contract/endpoints.yaml.
#   jacoco-report.sh            -> work/jacoco/report.xml, report.csv, contract-coverage.md, contract-coverage.csv
# Needs: java, python3, docker (only to read the class files out of the reference image; the container need not run).
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
. "$here/versions.env"
JACOCO_VERSION="${JACOCO_VERSION%% *}"
j="$here/work/jacoco"; exec_file="$j/jacoco.exec"
[ -s "$exec_file" ] || { echo "no $exec_file (run ref.sh up-jacoco, the corpus, then ref.sh down)" >&2; exit 1; }
cli="$j/jacococli.jar"
if [ ! -f "$cli" ]; then   # same source as the agent: Maven Central, nodeps classifier = self-contained CLI
  t="$(mktemp -d)"; trap 'rm -rf "$t"' EXIT
  curl -sfL -o "$t/c.jar" "https://repo1.maven.org/maven2/org/jacoco/org.jacoco.cli/$JACOCO_VERSION/org.jacoco.cli-$JACOCO_VERSION-nodeps.jar"
  mv "$t/c.jar" "$cli"
fi
classes="$j/classes"   # the exact jars that ran: taken from the image, not from a rebuilt tree
if [ ! -d "$classes" ]; then
  mkdir -p "$classes.tmp"
  docker run --rm --entrypoint tar "$IMAGE" -C /opencast/system/org/opencastproject -cf - . | tar -xf - -C "$classes.tmp" --include '*.jar'
  mv "$classes.tmp" "$classes"
fi
# Bundles embed third-party classes (h2 …) that clash in the analyser; the agent only instruments org.opencastproject.*, so only those are unpacked.
flat="$j/classes-flat"
if [ ! -d "$flat" ]; then
  mkdir -p "$flat.tmp"
  while IFS= read -r f; do unzip -qo "$f" 'org/opencastproject/*' -x '*/package-info.class' -d "$flat.tmp" 2>/dev/null || true; done < <(find "$classes" -name 'opencast-*.jar' | sort)
  mv "$flat.tmp" "$flat"
fi
java -jar "$cli" report "$exec_file" --classfiles "$flat" --xml "$j/report.xml" --csv "$j/report.csv" >/dev/null
python3 -I "$here/../tools/jacoco-contract-report.py" --xml "$j/report.xml" \
  --out-md "$j/contract-coverage.md" --out-csv "$j/contract-coverage.csv"
echo "wrote $j/contract-coverage.md"
