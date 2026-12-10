# Corpus v0 (task P0-6)

Scenarios for the L2 runner (`../oc-harness`, format: [../docs/scenario-format.md](../docs/scenario-format.md)). They are the oracle for all later
parity tests: every scenario is recorded once against the reference (`golden/l2/<name>.json`) and later replayed against the new system.

```
corpus/<area>/<scenario>.json     generated from ../corpus-src (do not edit the JSON, edit the Python source and run  python3 -I corpus-src/build.py)
corpus/media/                     tiny fixtures (png, vtt, txt, DC xml, a 25 KB zipped media package); video/audio fixtures are generated with ffmpeg at run time
INDEX.md                          every scenario with its description, tags and endpoints, plus all scenario-local normaliser rules (generated)
ENDPOINT-MATCH.md                 which inventory endpoints a scenario step addresses statically (generated, `tools/corpus-index.py`)
```

Scenario names are unique across areas (the golden file is named after the scenario). `INDEX.md` is the complete list; this file explains the organisation.

## Areas

| Area | What | Source of the scenarios |
|---|---|---|
| `static` | UI entry pages, redirects, docs pages | endpoint inventory (static aliases, servlets) |
| `info` | system / version / service registry / organization, all shipped workflow definitions | inventory, `etc/workflows/*.yaml` |
| `admin-ng` | Admin UI backend: lists, users, groups, ACLs, themes, user settings, playlists, event lifecycle (upload, details tabs, comments, bulk), recorded UI page loads | inventory, Admin UI sources (`reference/work/ui-src`), **browser recordings** |
| `series` | series through the External API, the Admin UI and the legacy series service | inventory, External API docs |
| `api-events` | External API events (create/upload, read options, list filters, metadata, ACL, media, publications), workflows, agents, statistics, security, playlists | External API docs (`docs/guides/developer/.../api/*.md`) |
| `ingest` | ingest service step by step, one call, zipped package, scheduling, errors; the P0-5 `ingest-fast-event` | inventory, `IngestRestService` |
| `workflow` | full schedule-and-upload run with publication + search + player + retract, utility workflows through the task dialog, failure path | shipped workflows |
| `scheduler` | capture agents, scheduled events through External API / Admin UI / scheduler REST | inventory |
| `search` | OAI-PMH protocol, search service queries, shipped UI configuration files | inventory, `etc/ui-config` |
| `misc` | static files + themes, URL signing, Tobira, studio API, working file repository, LTI, editor, adopter | inventory |

## Sources (task P0-6 a–d)
- **(a) shipped workflows / profiles:** every workflow in `etc/workflows` is read (definitions through three endpoints, `info-workflow-definitions`); `schedule-and-upload`, `publish-uploaded-assets`, `fast`, `noop`,
  `duplicate-event`, `copy-event-to-series`, `republish-metadata`, `retract`, `partial-error` (through failures) and the `partial-*` includes run for real. Encoding profiles run through those workflows
  (`fast.http`, `search-cover.http`, `player-preview.http`, the `partial-preview` / `partial-publish` profiles); `etc/encoding` has no REST surface that is external. `etc/ui-config` is covered by `ui-config-files`.
- **(b) repository test resources / sample media:** the opencast repository's sample media are large; the corpus instead *generates* small media with ffmpeg (`testsrc` + sine, 2–6 s, 160x120–320x240, audio-only m4a, video-only)
  and keeps a few small hand-made files in `media/` (png, vtt, txt, DC xml) plus a 25 KB zipped media package built from a generated clip. Ingest and External API formats follow the docs and the unit-test payloads.
- **(c) endpoint inventory:** `ENDPOINT-MATCH.md` lists what is addressed and what is not (and why, see below).
- **(d) browser-recorded flows:** `../tools/ui-record.mjs` drives a headless browser through Playwright (chromium by default, `BROWSER=firefox` or `webkit` work too; node 22+; one-time setup in `harness/tools`: `npm ci && npx playwright install chromium`; no other dependencies) against the reference and records the XHR/fetch calls of every
  Admin UI page and of the clicks that open dialogs (event details with all tabs, new-event wizard, series wizard, themes/ACL/user details, ...) and of the player/editor/studio pages. The recordings are kept in
  `../corpus-src/ui-recordings/`; `ui_routes.py` turns them into the scenarios `ui-admin-event-details` and `ui-admin-routes`, replacing the ids the UI happened to show with ids the scenario creates.
  The built-in browser pane refused `localhost` in this session (navigation denied), hence a scripted browser; see "Browser-recorded flows" below.

## Results of corpus v0 (2026-10-21)
- 46 scenarios, about 1100 steps; recorded on a fresh reference (46 pass), replayed on the same, used system (empty diff after the normaliser fixes described in INDEX.md / normalizers/README.md) and once more on a fresh system.
- External-contract coverage under JaCoCo: **332 of 385 handlers of external endpoints executed (86.2 %)**, whole reference 36.5 % of instructions, details and the prioritised list of what is missing in [COVERAGE.md](COVERAGE.md).
  Statically, 348 of 380 inventory endpoints classified `external` are addressed by a step ([ENDPOINT-MATCH.md](ENDPOINT-MATCH.md)); the rest are unreachable on this reference (plugins disabled, LTI sessions, remote proxies, outbound calls), reasons per endpoint in COVERAGE.md.
- Normalisation needed: the global rules in `../normalizers/rules.json` (3 added), five built-in behaviours (documented in `../normalizers/README.md`), and 38 scenario-local rules (INDEX.md lists each with its reason).

## What is not covered, and the order in which to close it
Per endpoint with reasons: [COVERAGE.md](COVERAGE.md) section 2 (53 external handlers not executed); error and option branches of executed handlers: section 3 (98 handlers below 50 % of their instructions); services behind the handlers: section 4.
1. **Branches of executed handlers (section 3)**: valid `from`/`to` for `/series/allInRangeAdministrative.json`, workflow deletion in a deletable state, `addPartialTrack` by URL, removal of an existing capture-admin recording, group members, `staticfiles` delete, XML playlist writes, more metadata types. Only new requests, no reference change.
2. **Operations that need a prepared event or workflow** (section 4, workflow operation handlers, composer / inspection / segmenter / waveform / timeline previews, caption conversion): more shipped-workflow runs with other media (audio only, two tracks with subtitles, long clips) and the `republish`, `delete`, `publish`, `studio-upload` with cutting variants.
3. **Needs an LTI launch** (9 handlers): the harness has no OAuth 1.0 signing yet.
4. **Needs reference configuration** (human decision, the reference stays unpatched otherwise): OAI-PMH record contents (a workflow with `publish-oaipmh`), Tobira configured (the Admin UI's Tobira page lookups answer 503 now), usertracking / lifecycle management / graphql / transcription plugins enabled, URL signing keys.
5. **Needs other node types** (7 remote-proxy handlers): a multi-node reference (Phase 1).

### Limits of the browser recordings (`corpus-src/ui-recordings/`)
The recorder clicks first-row buttons and tabs; a click finds nothing when the screen has no such element, and the recording then holds no calls for it
(`... -> false` in the step label). On a fresh reference (it starts empty, apart from the admin user, the default group and ACLs) this affects:
- **Series details** (`admin-series.json`, 4 of 4 clicks): no series exists, so the first-row details and the three tabs behind it are not recorded. To close it:
  create a series before recording and let `ui_routes.py` replace its id, as it does for events, ACLs and themes (`ui-admin-routes` already creates a series).
- **Theme details** (`admin-themes.json`): the committed recording was made while a theme existed (the details calls are in it); a fresh reference has none,
  so re-recording that flow without creating a theme first would lose them.
- **The two wizards** (`admin-event-wizard.json` 4 of 5, `admin-series-wizard.json` 2 of 3): "Next step" stays disabled until the required fields are filled, so only the
  first step of each wizard is recorded.
- **Event details, Statistics tab** (`admin-events.json`, 1 of 8): the tab was not found; the cause has not been investigated.
Re-record only on a fresh reference that holds an event (`ref.sh smoke` creates one), and check the `-> false` steps afterwards.

## Design rules for scenarios
- **Self contained and clean:** each scenario creates what it needs with its own generated ids/tags, observes only its own entities (filters by tag / id) and deletes them at the end, so recording and replay on a used system give the
  same result. Global lists are observed only through filters or by status/type (`"body": "none"`).
- **Waiting is polling** on External API state (`processing_state`, workflow `state`, event 404 after delete); no sleeps.
- **Statuses are wide on purpose where the reference answers differently by state** (`expect` lists), but the actual status is always part of the observation, so the new system must answer the same.
- **Error responses are part of the contract** (status and message), except where the reference itself is unstable (see "Flaky").
- Wall clock, generated ids, numeric database ids (captured ones), host names and encoder-dependent sizes are normalised (INDEX.md lists scenario-local rules; global ones are in `../normalizers`).

## Running
```bash
cd reference && REF_OVERLAY=compose.no-osearch-port.yml ./scripts/ref.sh up   # overlay only if host port 9200 is taken
cd ../harness
./oc-harness record corpus --report-md reports/record.md     # on a fresh reference
./oc-harness replay corpus --report-md reports/replay.md      # diff with golden/l2 (empty on a deterministic reference)
python3 -I corpus-src/build.py                                 # regenerate corpus/ from corpus-src/
python3 -I tools/corpus-index.py                               # regenerate INDEX.md and ENDPOINT-MATCH.md
tools/ui-record-all.sh <published-event-id>                    # re-record the browser flows (needs node and Playwright, see above)
```
A full run takes about 22 minutes on an Apple-silicon laptop (the long ones are the encoding workflows: `workflow-publish-engage-oaipmh` ≈ 6 min, `ingest-studio-flow` ≈ 5 min, `workflow-admin-tasks` ≈ 4 min).
Start a fresh reference for recordings and wait: `adminng-00-wait-for-startup` (first scenario) waits for the default ACLs, which appear about 45 s after `/info/me.json` first answers.

## Behaviour of the reference that the corpus records as is
These are defects or oddities of the pinned reference. A scenario step observes them (status and body), so the new system has to reproduce them or a human has to record a deviation in `contract/deviations.md`.
They were found while writing the corpus; none was "fixed" or avoided silently.

| Where | Reference behaviour | Scenario |
|---|---|---|
| `GET /api/events?offset=N` with N at or beyond the result size | HTTP 500 instead of an empty list | `apievents-upload-crud` / `list-paging-beyond-end` |
| `GET /api/groups/{id}` | `members` is serialised as the string `{IndirectSet: not instantiated}` (lazy JPA collection leaks into JSON) | `adminng-groups-lifecycle` |
| `POST /ingest/addDCCatalog` with the Dublin Core url-encoded in a multipart field (what Opencast Studio sends: `encodeURIComponent`) | 400 `Content is not allowed in prolog.` (no decoding) | `ingest-studio-flow` / `dc-url-encoded` |
| `POST /ingest/ingest/{unknown workflow}` | 200, a workflow instance is created | `ingest-errors-and-discard` |
| `DELETE /recordings/{id}` for an unknown id | 500 (404 expected) | `scheduler-legacy-recordings` |
| `POST /admin-ng/event/bulk/conflicts` with non-scheduled events | 500 `ClassCastException` | `adminng-event-bulk` |
| `GET /signing/sign` without `url` | 500 `NullPointerException` (Jetty HTML page) | `misc-small-services` |
| `GET /lti-service/jobs` without an LTI session | 500 `Series id cannot be null` | `misc-small-services` |
| `DELETE /admin-ng/series/{id}/tobira/{path}` without Tobira | 500 (the sibling calls answer 503) | `serviceregistry-and-tobira-admin` |
| list providers `comments_resolution` / `comments_reason` | 500 | `adminng-resource-lists` |
| `studio-upload` with Studio's SMIL cutting catalog | workflow fails in the cut operation (`Unable to process SMIL: null`) | not in the corpus (documented in `ingest-studio-flow`) |
| any error response of a JAX-RS endpoint, **only under concurrent requests** (browser) | sporadically HTTP 500 (CXF `Fault` / `NullPointerException` in the fault handler); seen on `/services/health.json`, `/admin-ng/event/new/metadata`, `/admin-ng/resources/ACL.DEFAULTS.json`, static JS assets | not reproducible by the sequential harness; see "Flaky" |

## Flaky or state-dependent behaviour
- **Concurrency:** the Admin UI fires many requests in parallel; during the browser recordings roughly one in ten answered 500 where a sequential repetition answered 200/404 (CXF fault-handler NPE in the log).
  The harness is sequential and has not hit it, but it is the first thing to suspect when a replay shows a lone 500.
- **Service state:** an ingest error sets the ingest service to `WARNING` in the service registry (`/services/services.json` `state`), and it stays until a successful call; `info-service-registry` therefore drops the per-service state fields.
- **Asynchronous deletes:** deleting a published event answers 202 and finishes later (retract workflow); scenarios poll for 404 before moving on. Deleting while any workflow is running on the event, or starting a second workflow on an event that is
  still running one, fails with 500 / 409 (`Can't start workflow ... because another workflow is running`): scenarios wait on `/workflow/mediaPackage/{id}/hasActiveWorkflows`.
- **Numeric ids** (workflow, operation, ACL, theme, comment, setting ids) are database sequence values; they are normalised when the scenario captured them and dropped/epoch-masked elsewhere (see INDEX.md rules).
- **Wall-clock dependent bodies:** capture agent calendars use locale-formatted dates (`Oct 21, 2026, 6:31:00 PM`, JVM locale dependent) unless `timestamp=true`; normalised by a scenario rule.
- **Encoder dependence:** sizes, checksums, bit rates of encoded media are dropped (ADR-0009); durations, dimensions, frame rates and stream presence are compared. A different FFmpeg build can still change `framecount` of re-encoded media; that field is dropped as well.
