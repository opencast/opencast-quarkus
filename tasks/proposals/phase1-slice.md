# Proposal: Phase 1 vertical slice (module list, port order, stubs)

Status: proposal for human review. Written 2026-10-21. Nothing in `ledger/` or `skeleton/` was changed. Sizes are `loc`
from `ledger/modules.csv`; dependencies from its `internal_deps` plus the `@Reference`s in the code and the Karaf
`feature.xml`. Risk counts are file counts from a grep of `opencast/modules` and are indicative.

## 1. Recommendation in short
* The slice is **48 more modules, about 107k lines** (plus `common` and the Phase 0 modules, already ported). That is
  a quarter of the code base, but 15k are `copy` APIs and about 18k are three modules that are mostly wiring
  (`composer-workflowoperation`, `workflow-workflowoperation`, `asset-manager-impl`).
* Slice workflow = `fast.yaml` **without** `series` and without scheduler use:
  `defaults, inspect, encode, image, tag, publish-engage, snapshot, cleanup`.
  It exercises ingest → workflow → inspect/compose (worker, over mTLS) → asset manager → distribution → search/publish.
* **Stub, don't port:** `kernel` (split, see 4), `userdirectory`, `authorization-manager`, `series-service-impl`,
  `scheduler-impl`, `urlsigning-service-impl`, all publication channels (oaipmh, youtube, configurable), statistics,
  themes, lifecycle, capture-admin, LTI, graphql, admin-service, external-api, index-service.
* **Keep the real search index** (decision D1): `workflow-service-impl`, `asset-manager-impl` and `search-service-impl`
  all inject the concrete `ElasticsearchIndex` class of `elasticsearch-index` (8.7k lines). A seam would mean editing
  all three callers; porting it also proves the OpenSearch client migration that Phase 1 should prove anyway.
* Distribution topology for the slice (decision D3): the Karaf `worker` does **not** carry `distribution-service-download`
  (it runs on presentation/allinone). With only admin and worker, put it on the worker so `publish-engage` is a second
  remote job type.

## 2. Closed module set

Already in `skeleton/modules` (Phase 0, not repeated): `common`, `common-jpa-impl`, `security-stub`, `persistence`,
`content-api/-impl`, `workflow-definition-api/-impl`, `serviceregistry-impl` (entities, repository, lease manager only),
`message-broker-api` (outside reactor), `mtls-spike`.
Dist: A = admin, W = worker, A+W = both. "Ext" = external endpoints in `endpoints.yaml` (internal ones in brackets).

### Layer 1: APIs and pure libraries (all `copy?`, jakarta rename; 19 modules, 15.6k)
`asset-manager-api` 2007, `inspection-service-api` 300, `working-file-repository-service-api` 287, `workspace-api` 289,
`metadata-api` 933, `list-providers-api` 899, `urlsigning-service-api` 330, `urlsigning-common` 964,
`elasticsearch-api` 747, `workflow-condition-parser` 502, `subtitle-parser` 691, `smil-api` 1019, `search-service-api` 578,
`series-service-api` 570, `scheduler-api` 1498, `publication-service-api` 387, `distribution-service-api` 517,
`composer-service-api` 2550, `ingest-service-api` 503. Dist A+W. No unported deps beyond `common`.
Risk: JAXB/Gson annotated types in APIs (`composer-service-api` job payloads, `scheduler-api`), mostly mechanical.
`message-broker-api` is already ported but must join the reactor.

### Layer 2: data and format libraries (4 modules, 19.7k)
| Module | Action | LoC | Unported deps | Dist | Risks |
|---|---|---|---|---|---|
| dublincore | adapt | 6201 | none | A+W | JAXB catalogs; 2 DS files; L1 golden cases (formats.md) |
| mpeg7 | adapt | 5894 | none | A+W | JAXB 4, big generated-style model; only needed by composer ops, golden test on catalog XML |
| workflow-service-api | adapt | 6893 | dublincore | A+W | 3 JPA entities; overlaps `workflow-definition-api` from P0-9, needs a mapping decision (D5); `WorkflowService` API is used by serviceregistry |
| authorization-xacml | adapt | 695 | workspace-api, P0-11 result | A | `jboss-xacml` + javax JAXB; **wait for the P0-11 spike**; ACL XML format must not change |

### Layer 3: platform services (6 modules, 13.8k)
| Module | Action | LoC | Unported deps | Dist | Ext (internal) | Risks |
|---|---|---|---|---|---|---|
| serviceregistry (finish `serviceregistry-impl`) | rewrite | 6166 (1.3k done) | workflow-service-api | A+W | 8 (33) | **core of ADR-0006**: replace `RestServiceTracker` by annotation registration, `RemoteBase`/`TrustedHttpClient` by mTLS client, job dispatcher + `/internal` paths; EclipseLink queries (3 NamedQuery files, 1 `org.eclipse.persistence` file); DS dynamic refs; injects `WorkflowService` and `IncidentService` (cycle) |
| shared-filesystem-utils | adapt | 520 | asset-manager-api, workflow-service-api | A+W | | 2 DS files, small |
| workspace-impl | adapt | 1130 | shared-fs-utils | A+W | | Quartz cleanup job, TrustedHttpClient fallback to WFR |
| working-file-repository-service-impl | adapt | 1925 | none | A+W | 9 (9) | **multipart upload** (commons-fileupload → Quarkus REST), `/files` split into external GET and internal writes (ADR-0006), range requests |
| list-providers-impl | adapt | 471 | none | A+W | | consumes content via `ContentSource` |
| smil-impl | adapt | 3581 | none | A+W | | injected unconditionally by composer and ingest; little OSGi |

### Layer 4: worker services and remote proxies (6 modules, 10.8k)
| Module | Action | LoC | Unported deps | Dist | Ext (internal) | Risks |
|---|---|---|---|---|---|---|
| inspection-service-ffmpeg | adapt | 2767 | none | W | 0 (4) | ffprobe command; L3 compares probed output; first mTLS job candidate |
| inspection-service-remote | adapt | 179 | none | A | | `RemoteBase` pattern, reference for all remotes |
| composer-ffmpeg | adapt | 5580 | smil-api | W | 0 (18) | `EncodingProfile` files via `ContentSource`/`ArtifactInstaller`, ffmpeg command construction (L1 golden), `EncodingProfileReadinessIndicator` |
| composer-service-remote | adapt | 754 | smil-api | A | | JSON/XML payloads of 18 job operations |
| distribution-service-download | adapt | 1317 | none | W (D3) | 0 (6) | writes to the download dir; URL layout of published media is **external contract** (formats.md) |
| distribution-service-download-remote | adapt | 229 | none | A | | |

Stand-alone worker milestone: after L3 + `inspection-*` a job can run admin → worker over mTLS (SPEC exit criterion).

### Layer 5: admin core (7 modules, 30.0k) and workflow operations (6 modules, 17.4k)
| Module | Action | LoC | Unported deps | Dist | Ext (internal) | Main risks |
|---|---|---|---|---|---|---|
| elasticsearch-impl | adapt | 2878 | elasticsearch-api | A | | RestHighLevelClient → `opensearch-java` (dep analysis 2.3), keep confined here |
| elasticsearch-index | adapt | 8752 | elasticsearch-impl, scheduler-api, workflow-service-api | A | 0 (6) | concrete class injected by 3 slice modules; `IndexRebuildService`/`IndexProducer` registries become `@All List<>`; Dev Services for OpenSearch |
| asset-manager-impl | adapt | 5684 | asset-manager-api, elasticsearch-index | A | 1 (14) | **EclipseLink→Hibernate**: 4 NamedQuery files, `org.eclipse.persistence` use, 4 entities, DBSession; AWS storage not in slice; `snapshot` Quartz job |
| asset-manager-storage-fs | adapt | 611 | | A | | `AssetStore` selection by config instead of `@Reference(target=…)` |
| workflow-service-impl | adapt | 4307 | workflow-service-api, elasticsearch-index | A | 2 (21) | **dynamic OSGi**: `addWorkflowOperationHandler` / `WorkflowDefinitionScanner` (→ `@All List<WorkflowOperationHandler>` + `ContentSource`); JPA persistence; index updates; Quartz; `ProfilesReadyIndicator` |
| search-service-impl | adapt | 2741 | elasticsearch-index, search-service-api | A | 2 (3) | NamedQuery (2 files), `SearchServiceIndex` IndexProducer, `/search/episode.json` response shape (player contract) |
| ingest-service-impl | adapt | 5076 | ingest-service-api, authorization-xacml | A | 22 (2) | **CXF multipart** (1 file) → Quarkus REST multipart, 22 external endpoints incl. addZippedMediaPackage; `TrustedHttpClient` for URL ingest |
| workflow-workflowoperation | adapt | 5368 | distribution-workflowoperation | A | | one module, ~25 handlers; many need services outside the slice (series, list providers, asset manager) → stubs or `quarkus.arc.exclude-types` in the admin distribution; `include` handler needs the workflow service |
| distribution-workflowoperation | adapt | 3619 | publication-service-api, search-service-api | A | | `publish-engage` needs `SearchService` locally; other handlers (AWS, YouTube, OAI-PMH) excluded via config |
| composer-workflowoperation | adapt | 7299 | mpeg7 | A | | many handlers, pure logic over `ComposerService`; mostly mechanical, large |
| inspection-workflowoperation | adapt | 304 | metadata-api | A | | small |
| asset-manager-workflowoperation | adapt | 653 | asset-manager-api | A | | **depends on `asset-manager-impl`** (breaks ADR-0002 rule 1): move the used types to the API first (D6) |
| analyze-mediapackage-workflowoperation | adapt | 127 | | A | | small |

External endpoints carried by the slice (all behind the classification in `endpoints.yaml`): `/ingest/*` (22),
`/files/*` GET (9), `/search/episode.json`, `/search/series.json`, `/workflow/definitions.{json,xml}`,
`/services/*` (8), `/assets/assets/...` (1) and the **published media URLs** (download distribution). Not in the
slice but visible to the Admin UI: everything under `/admin-ng/*`, `/api/*` (they need `index-service`).

## 3. Stubs instead of ports
| Replaced by | Instead of | Notes |
|---|---|---|
| `security-stub` (done) + `StubAclServiceFactory` (new, to verify where `AclServiceFactory` lives) | `kernel` security, `userdirectory`, `authorization-manager` | No ACL evaluation in the slice; published ACL XML is still produced by `authorization-xacml` |
| `StubSeriesService` (in-memory, not found / empty) | `series-service-impl` (3.8k, ES + ACL entangled) | `series` operation, series ACL and series metadata are not in the slice workflow |
| `StubSchedulerService` | `scheduler-impl` (6.2k, 28 external endpoints) | `/ingest/schedule` returns an error; `ingest-service-impl` and workflow still compile |
| no-op `UrlSigningService` | `urlsigning-service-impl` | signing is off in the default config; `urlsigning-*-api` stay |
| exclude handlers via `quarkus.arc.exclude-types` | publication channels, themes, comments, statistics, lifecycle | keeps one-implementation-per-API intact |
| `kernel`: not ported as a module | bundle info, https/proxy filters, mail, Spring security, REST tracker | what is needed moves into `serviceregistry-impl` (registration) and `security-stub`; `SmtpService` waits for notification ops (D2) |
| in-memory `MessageBroker` (api only) | message-broker-impl | check that no slice module calls it |

## 4. Port order, parallelism, effort
An "agent-session" is one module or concern ported in its own worktree, with tests, ledger row and report.

| Layer | Content | Parallel sessions | Sessions | Starts after |
|---|---|---|---|---|
| 1 | APIs, grouped five per session | 4 | 4 | now |
| 2 | dublincore, mpeg7, workflow-service-api (+ reconcile with `workflow-definition-api`), authorization-xacml | 4 | 5 | L1 for deps; xacml needs P0-11 |
| 3 | serviceregistry (2 sessions: registration/dispatch, mTLS client + `RemoteBase`), workspace+shared-fs, WFR, list-providers, smil-impl | 4 | 6 | L1/L2 |
| 4 | inspection pair first (**mTLS milestone**), then composer pair, distribution pair; stand-alone worker distribution | 3 | 5 | L3 (inspection only needs `RemoteBase`) |
| 5a | elasticsearch-impl → elasticsearch-index (serial, 2 sessions, OpenSearch client) | 1 | 3 | L2 |
| 5b | asset-manager-impl (+storage-fs), workflow-service-impl, search-service-impl, ingest-service-impl | 4 | 8 | 5a and L3 |
| 5c | the six workflow-operation modules (can start right after L2; no dependency on 5a/5b to compile) | 3 | 6 | L2 |
| 6 | admin + worker distributions with the slice workflow, `Stub*` module, corpus scenarios, L1–L3 differential runs | 2 | 6 | all |

**Ordering note (2026-10-21):** human review is deferred until something runs (SPEC section 7), so the plan should reach a thin
runnable system early: after Layers 1-3, build the inspection pair plus a worker distribution first and call it from an
admin node over mTLS (the Layer 4 mTLS milestone), and put the guided review of serviceregistry there. Ingest, workflow and
asset manager then build on a system that already runs. Every module report includes the port-diff residue summary.

**Rough total: 40 agent-sessions** (range 32–50), critical path about 7 sequential steps: L1 → L2 → serviceregistry →
inspection (mTLS milestone) → elasticsearch-index → workflow-service-impl → distributions + L3. Human review time is the
real bottleneck: reviews of `serviceregistry`, `asset-manager-impl`, `workflow-service-impl`, `ingest-service-impl`
(the four modules with behaviour risk and external or multi-node contract).
The riskiest unknowns, in order: dispatcher/mTLS client in L3; Hibernate query parity in `asset-manager-impl` and
`serviceregistry`; OpenSearch client port; multipart handling in WFR and ingest.

## 5. Decisions needed from a human (SPEC section 9)
| # | Decision | Recommendation |
|---|---|---|
| D1 | Real OpenSearch in the slice (port `elasticsearch-impl/-index`) or a seam with a no-op index? Adds a dependency (`opensearch-java`) and touches the persistence/search design | Real; it is needed by Admin UI parity anyway and by L3 "index documents" |
| D2 | `kernel` is split up and not ported as a module (security → stubs, registration → serviceregistry, rest, bundleinfo/filters dropped, mail later) | Approve; record per-package fate in the ledger notes |
| D3 | Worker distribution carries `distribution-service-download` in the slice (differs from Karaf topology) | Approve for the slice; real topology returns with the presentation node in Phase 3 |
| D4 | Stub `authorization-manager`, `userdirectory`, series and scheduler: temporary behaviour drops (no ACL enforcement, no series/scheduling) | Approve as slice-only, listed in `contract/deviations.md` |
| D5 | `workflow-service-api` JPA mapping vs `workflow-definition-*` (persistence mapping change, new schema) | One owner session decides, human reviews the mapping |
| D6 | Move `asset-manager-impl` types used by `asset-manager-workflowoperation` into the API | Approve (structure rule) |
| D7 | Slice workflow without `series`/scheduler is the Phase 1 corpus basis | Approve; full `fast`/`publish` return in Phase 3 |
| D8 | Quartz (`quarkus-quartz`) for cleanup/snapshot jobs in workspace, WFR, workflow, asset manager | Allowed by the dependency analysis; confirm for ADR-0011 |

## 6. Ledger rows to mark `phase1` (describe only)
Proposal: a new edited column `phase` in `modules.csv` (kept by `make-ledger.py`, value `1` for the rows below), or the
note prefix `phase1:` if the column is unwanted. 48 modules:
* **L1:** asset-manager-api, inspection-service-api, working-file-repository-service-api, workspace-api, metadata-api,
  list-providers-api, urlsigning-service-api, urlsigning-common, elasticsearch-api, workflow-condition-parser,
  subtitle-parser, smil-api, search-service-api, series-service-api, scheduler-api, publication-service-api,
  distribution-service-api, composer-service-api, ingest-service-api
* **L2:** dublincore, mpeg7, workflow-service-api, authorization-xacml
* **L3:** serviceregistry, shared-filesystem-utils, workspace-impl, working-file-repository-service-impl,
  list-providers-impl, smil-impl
* **L4:** inspection-service-ffmpeg, inspection-service-remote, composer-ffmpeg, composer-service-remote,
  distribution-service-download, distribution-service-download-remote
* **L5:** elasticsearch-impl, elasticsearch-index, asset-manager-impl, asset-manager-storage-fs, workflow-service-impl,
  search-service-impl, ingest-service-impl, workflow-workflowoperation, distribution-workflowoperation,
  composer-workflowoperation, inspection-workflowoperation, asset-manager-workflowoperation,
  analyze-mediapackage-workflowoperation
* Already done in Phase 0 (mark `phase1`, status as is): common, common-jpa-impl, message-broker-api.
* Stubbed in the slice (keep `adapt?`/`defer?`, note `phase1: stubbed`): kernel, userdirectory, authorization-manager,
  series-service-impl, scheduler-impl, urlsigning-service-impl, scheduler-remote, series-service-remote.

Ledger action suggestions: `serviceregistry` `adapt?` → `rewrite` (registration, dispatcher, remote base; see
ADR-0006); `kernel` `adapt?` → `drop` for bundleinfo/filters and `defer` for security, pending D2.

## 7. Open points to verify before starting
* Where `AclServiceFactory` and `IncidentService` live and whether `serviceregistry` really needs `WorkflowService`
  at start-up (it is a `@Reference` in the old code; a cycle in CDI).
* Whether the worker needs `workflow-service-remote` (Karaf worker feature has it, composer/inspection do not use it).
* Which of the ~25 handlers in `workflow-workflowoperation` need services outside the slice; the exclude list is
  derived per handler when the module is ported.
* `internal_deps` comes from poms and misses runtime `@Reference` edges; the list above adds those by hand
  (series, scheduler, user directory, ACL), so re-run a check once `Stub*` is in place.
