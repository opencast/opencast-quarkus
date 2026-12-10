# Differential testing harness

The harness described in SPEC section 6 and ADR-0009. First version (task P0-5): scenario format, L2 HTTP runner,
normalisers, diff report, record / replay against the reference, L1 golden-file format with comparator, JaCoCo
reduction. Not yet there: the Java L1 recorder (designed, see [docs/l1-golden.md](docs/l1-golden.md)), L3 side
observations, per-endpoint / per-module pass-rate aggregation. Corpus v0 (P0-6) is in [corpus/](corpus/README.md).

```
harness/
  oc-harness      CLI (python3, standard library only)       ocharness/   its code
  corpus/<area>/  scenarios (declarative JSON, generated from corpus-src/), README / INDEX    docs/scenario-format.md
  corpus-src/     Python sources of the corpus (build.py), browser recordings, try/sum helpers   tools/  ui-record.mjs (browser recorder, Playwright), corpus-index.py
  normalizers/    rules that make two runs comparable (rules.json + README)
  golden/l2/      recorded L2 results, golden/l1/  L1 golden files
  docs/           scenario format, L1 golden design        tests/  offline unit tests
  work/ reports/  git-ignored: cached fixtures, reports
```

## Language choice
Python 3 (standard library only, no pip, no build step) instead of Java. Reasons: the repository's tooling (`tools/`,
`reference/scripts`) is already stdlib Python and the host already needs `python3`; the Java standard library has no JSON
and no YAML parser, so a Java harness would need Jackson or SnakeYAML as a dependency outside the Quarkus BOM (a human
decision, ADR-0011); the runner is an HTTP client, a diff and a few regexes, for which Python is quicker to evolve and to
read. The Java parts, where Java is unavoidable (calling old classes for L1), only have to read and write the plain
JSON golden format, using whatever JSON library the module under test already has. Python 3.9 or newer (standard library only) is required.

## Quick start
```bash
cd reference && ./scripts/ref.sh up                          # or up-jacoco; ~3 min
cd ../harness
./oc-harness list
./oc-harness record corpus/ingest/ingest-fast-event.json            # run against $OC_URL (default http://localhost:8080), store golden/l2/…
./oc-harness replay corpus/ingest/ingest-fast-event.json            # run again, diff with the recording: PASS
./oc-harness replay corpus --set title="Changed"             # deliberate change: readable DIFF
./oc-harness compare corpus --other-target http://new:8081 --other-no-auth   # two live systems (reference vs new)
./oc-harness l1-compare golden/l1/x.json build/x.json
PYTHONPATH=. python3 -I -c "import sys; sys.path.insert(0,'.'); import unittest; unittest.main(module='tests.test_harness', argv=['x'])"
```
Exit code 0 = all pass, 1 = differences, 2 = errors (step failed, timeout, missing recording).
`--save-raw DIR` (P0-6) keeps the unnormalised responses of a run; after a change of the normaliser rules,
`./oc-harness renorm DIR` regenerates the golden files from such a dump and `./oc-harness rediff DIR_A DIR_B` compares two dumps (two runs of the
reference, or reference and new system) with the current rules, without running any system again.
`--report-md FILE` / `--report-json FILE` write reports. `--target`, `--auth user:pw`, `--no-auth`, `--alias host` exist for
each side (`--other-…` for the second); env `OC_URL`, `OC_AUTH`.

## Corpus (P0-6)
[corpus/README.md](corpus/README.md): 45 scenarios in `corpus/<area>/`, generated from `corpus-src/`; every scenario and endpoint in [corpus/INDEX.md](corpus/INDEX.md);
coverage of the external contract in [corpus/COVERAGE.md](corpus/COVERAGE.md) (`reference/scripts/corpus-coverage.sh`).

## Coverage
```bash
cd reference && ./scripts/ref.sh up-jacoco     # run `harness/oc-harness replay corpus` (or any traffic) …
./scripts/ref.sh down                          # … stop cleanly: flushes work/jacoco/jacoco.exec
./scripts/jacoco-report.sh                     # work/jacoco/contract-coverage.md / .csv
```
The script runs the JaCoCo CLI (fetched from Maven Central like the agent, see
[tasks/proposals/harness-tooling.md](../tasks/proposals/harness-tooling.md)) against the exact jars of the reference image and
[tools/jacoco-contract-report.py](../tools/jacoco-contract-report.py) reduces the result to the endpoints of
`contract/endpoints.yaml` (default: classification `external`): executed or not, instruction / line coverage of each handler;
servlets at class level. Code below the handlers is not attributed to endpoints yet (follow-up).


## Idea
Run the same scenario against the reference (old Opencast, frozen, ADR-0009) and the new system, normalise both
results and compare them. Any difference is a bug in the new system, an accepted deviation (recorded in the ledger
with a human decision), or a missing normalisation rule.

## Scenarios
Declarative JSON files ([docs/scenario-format.md](docs/scenario-format.md)) with ordered steps:
- HTTP request (method, path, headers, body or multipart parts), expected status class,
- wait conditions (job / workflow finished, search index contains an event),
- captures (extract IDs from responses for later steps),
- a list of observations to compare (response bodies, mediapackage XML, search results, final workflow state).

## Levels
| Level | Runs where | Compares |
|---|---|---|
| L1 | in-process, per module | outputs of copied code against golden files recorded from the reference's classes |
| L2 | HTTP against both systems | normalised responses |
| L3 | HTTP + side observations | mediapackage, published elements, index documents, normalised DB state, ffmpeg command lines, probed properties of outputs |

L1 golden recording runs the reference's code (a small recorder that calls classes from the old modules with scenario
inputs and writes outputs), then the new module's test replays the same inputs.

## Normalisation (each rule is documented and reviewed)
Generated IDs (map consistently per run), timestamps and durations, host names and ports, URL prefixes, ordering of
unordered collections, whitespace / attribute order in XML (canonicalise), file names generated at runtime, version
strings. Authentication is stripped on the new side (ADR-0008).

## Coverage
The reference runs with the JaCoCo agent during the corpus; the report is reduced to the paths that belong to the
external contract (`contract/endpoints.yaml`). Uncovered paths become tasks for agents to write scenarios;
what stays uncovered is reviewed by a human and listed.

## Reports
Per scenario: pass / diff / error, with the diff. Per endpoint and per module: pass rate, linked from the ledger.

## Constraints
- Media output is not byte-identical: compare commands and probed properties, not bytes.
- The reference must be deterministic enough: pin the version, start from a clean state per run (the dev compose
  setup persists no data).
- No adopter data is assumed; scenarios must be generated or recorded from synthetic input.
