# Reference build

The frozen old system used as the oracle for differential testing (ADR-0009). Built by task P0-1.

## Pins (see [versions.env](versions.env))
- **Opencast:** `opencast/` at commit `6c17574425cfefbcdaccfac8f49b5bdc0b8da52c` (2026-10-14, 22-SNAPSHOT; also upstream `develop` HEAD at the time).
- **Submodules** (initialised by the image build via `git submodule update --init --recursive`, so they follow the pins in the Opencast tree):
  | Module | Repository | Commit |
  |---|---|---|
  | `modules/admin` | opencast/admin-interface | `10f78d7e307fb1050803da30175314290d4903b5` |
  | `modules/editor` | opencast/editor | `ca34cd6ef1e9086a0b01b996571163f4c1878142` |
  | `modules/studio` | opencast/studio | `87c650eb9c672d691927754bae2be743b3983963` |
- **Container recipe:** upstream [opencast/opencast-docker](https://github.com/opencast/opencast-docker) at `86f90b420ed9d9d829b182ae689cd3c2581c6784`
  (Dockerfile, pinned FFmpeg build, entrypoint). We build its `allinone` image from the pinned Opencast commit; the checked-in `opencast/` directory is never touched.
- **OpenSearch:** `opensearchproject/opensearch:3` plus the `analysis-icu` plugin ([opensearch.Containerfile](opensearch.Containerfile), same as the dev recipe).
  The base tag is not digest-pinned yet; pin it once the tag choice is reviewed.
- **JaCoCo agent:** 0.8.12, downloaded from Maven Central on first `up-jacoco`.
- Database: bundled H2 (develop distribution). No volumes, so every `up` is a clean system.

## Commands
Requires Docker (or OrbStack) with compose, `ffmpeg` and `python3` on the host (smoke test generates its media). Port 8080 and 9200 on localhost must be free.

```bash
./scripts/ref.sh image       # build opencast + opensearch images (first time ~20 min; clones sources inside the build)
./scripts/ref.sh up          # clean start, waits until healthy (about 3 min)
./scripts/ref.sh smoke       # ingest a generated clip via addMediaPackage/fast, wait for the workflow: prints SMOKE OK
./scripts/ref.sh health      # authenticated GET /info/me.json
./scripts/ref.sh logs        # follow Opencast log
./scripts/ref.sh reset       # down + up (clean state)
./scripts/ref.sh down        # stop and remove containers
./scripts/ref.sh up-jacoco   # same as up, with the JaCoCo agent; execution data in work/jacoco/jacoco.exec
```
For JaCoCo, stop with `down` (clean stop) so the exec file is flushed. Login: `admin` / `opencast`. Admin UI: http://localhost:8080.

`OC_URL` overrides the base URL used by `health.sh` and `smoke.sh`.

Added in P0-6 (scripts only, the build is untouched):
- `REF_OVERLAY=compose.no-osearch-port.yml ./scripts/ref.sh up` does not publish OpenSearch on host port 9200 (needed on machines where a developer's own OpenSearch uses 9200; Opencast reaches it over the compose network).
- `./scripts/corpus-coverage.sh [replay|record]` runs the harness corpus against a fresh JaCoCo reference and writes the external-contract coverage report to `harness/corpus/COVERAGE.md` (see [../harness/corpus/README.md](../harness/corpus/README.md)).
- Run the harness against `http://localhost:8080` (not `127.0.0.1`): the reference calls itself `localhost:8080` in every URL it returns; the harness aliases both spellings, but recordings are easier to read that way.

## Verified (2026-10-15, Apple Silicon, OrbStack)
`image` → `up` → `smoke` passed on the plain and the JaCoCo variant; `down` flushed `jacoco.exec` (≈67 KB after the smoke run).
Not yet verified: a fresh machine / fresh clone, amd64 hosts, and Admin UI login in a browser.

## Notes
- The workflow status is read from the External API (`/api/events/<id>`, field `processing_state`); `/workflow/instances.json` does not exist in this version.
- `work/` is git-ignored: it holds the upstream docker clone, build logs and JaCoCo data.
- **Rules:** the reference is read-only; do not patch it. If it must change to be testable (for example a fixed clock),
  the patch is a documented, minimal overlay and is itself reviewed.
