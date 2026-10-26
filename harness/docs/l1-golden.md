# L1 golden files: recorder and replayer design

Purpose: code that is copied almost unchanged (mediapackage, dublincore, SMIL, MPEG-7, caption converters, condition
parser, ffmpeg command construction, URL signing, ACL evaluation …) must give the same output for the same input.
Status: **format, validator and comparator are implemented** (`oc-harness l1-compare`); the Java recorder is designed here and
written with the first L1 module (P0-7, `common`).

## Flow
```
cases (inputs, hand-written or generated)           harness/golden/l1/<suite>.cases.json   (optional, inputs only)
        │
        ├── RECORD: reference classes ──► harness/golden/l1/<suite>.json            (committed, "expected")
        │     (Java recorder on the classpath of the old modules,
        │      built from the pinned commit; re-run only when reference/versions.env changes)
        │
        └── REPLAY: new module's test calls the ported class with the same inputs
                    ──► <module>/target/golden/<suite>.json                          (build output, "actual")

oc-harness l1-compare harness/golden/l1/<suite>.json <module>/target/golden/<suite>.json
```
Both sides write the **same file format**, so the comparison, the normalisers and the diff report are the ones used at L2; no
normalisation code has to exist in Java. A module test may additionally assert strict equality for outputs it knows to be
deterministic, and call `l1-compare` only to produce the readable report on failure.

## File format (schema 1)
```jsonc
{
  "schema": 1, "level": "L1", "suite": "mediapackage-roundtrip",
  "subject": "org.opencastproject.mediapackage.MediaPackageBuilderImpl#loadFromXml + MediaPackageImpl#toXml",
  "recorded_from": {"opencast_commit": "6c17…", "recorder": "org.opencastproject.harness.l1.MediaPackageRecorder"},
  "cases": [
    { "id": "minimal-track",                         // unique, stable: the join key between recording and replay
      "input":  {"kind": "xml", "value": "<mediapackage …/>"},     // or {"file": "inputs/minimal-track.xml"}
      "output": {"kind": "xml", "value": "<mediapackage …/>"} }    // kind: json | xml | text | exception
    ,{ "id": "bad-input", "input": {…},
       "output": {"kind": "exception", "class": "org.opencastproject.mediapackage.MediaPackageException", "message": "…"} }
  ]
}
```
The exception class is compared by name, so the new module must keep (or the deviation list must record) the exception
type; internal package renames (e.g. `javax` → `jakarta`) are covered by adding a `regex` rule to the suite's normaliser block.

## Recorder (Java, to be written in P0-7)
- A tiny runner `L1Recorder` with one interface, `Subject { Object apply(Case c) }`; one `Subject` per suite, living in the
  reference-side tooling (not in `opencast/`). It loads cases, calls the old class, serialises with the JSON library already
  present on the old classpath, and writes the golden file.
- It is compiled and run against the **jars of the reference build** (`reference/work/jacoco/classes` after a JaCoCo run, or the
  image's `/opencast/system`), so the recorded behaviour is that of the pinned commit and nothing is rebuilt.
- Cases can also be harvested: the L2 reference run logs bodies (mediapackage XML, ACLs) that become inputs for suites.
- Generated inputs are synthetic (no adopter data). Time, randomness and file-system dependent parts are fixed by the
  recorder (clock, id generator) or are left to the normalisers.

## Replay (new module)
Each suite is one JUnit test: read the cases from the golden file, call the ported class, write the actual file. The harness
Maven wiring (a small test-support artifact reading and writing this format) lands with P0-7; until then
`oc-harness l1-compare` is the only consumer. Example pair: [../tests/fixtures/](../tests/fixtures/).
