# Differential testing harness

Design for the harness described in SPEC section 6 and ADR-0009. Nothing is implemented yet (task P0-5). The
empty folders are placeholders.

```
harness/
  corpus/       scenarios (declarative), media fixtures, recorded UI flows
  normalizers/  rules that make two runs comparable
  golden/       L1 golden files recorded from the reference build
```

## Idea
Run the same scenario against the reference (old Opencast, frozen, ADR-0009) and the new system, normalise both
results and compare them. Any difference is a bug in the new system, an accepted deviation (recorded in the ledger
with a human decision), or a missing normalisation rule.

## Scenarios
Declarative files (format to be chosen in P0-5; YAML or JSON) with ordered steps:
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
