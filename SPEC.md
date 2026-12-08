# Opencast → Quarkus rewrite: specification

Status: **draft v0.2** (2026-10-15). Written from the planning discussion; the seven open questions of section 11 were
answered on the same day. ADRs marked *Proposed* still need a human decision. **Progress** is not tracked here: see
"Where we are" in [README.md](README.md) and the ledger. Background analysis: [dependency-analysis.md](dependency-analysis.md).

## 1. Goal

Replace the OSGi/Karaf-based Opencast runtime with a Quarkus application, keeping the existing modular structure and
as much of the existing code as makes sense, with as little behaviour change as possible for **external** clients.
AI agents do most of the work; humans steer, review and decide.

The old and the new system are **not** meant to run side by side in production. The old system exists only as a
frozen *reference* for testing (see section 6).

## 2. Scope

**In scope for the prototype / first release**
- The full processing and publishing pipeline: ingest, scheduler, workflow engine, workflow operations, processing
  services (inspect, compose, …), asset manager, search/index, series, publication, distribution.
- Multi-node operation with the existing node roles (admin, adminpresentation, allinone, ingest, presentation, worker).

- Everything the unchanged UIs and external clients call (section 3).
- Migration tooling for databases, files and user-authored content (section 8).

**Out of scope for now (kept as seams, see ADR-0008)**
- Authentication and authorisation (Spring Security layer and everything built on it). Rewritten later with OIDC for
  users, Basic for API clients, Digest for ingest / capture agents (prototype exists in `digest/`).
- Multi-tenancy. Later: database-per-tenant.
- Karaf-specific features: plugin manager, Karaf shell, dynamic feature installation.
- Native images.

## 3. The external contract

Behaviour must stay the same, as far as practical, for everything that external systems use:

| Area | Notes |
|---|---|
| REST APIs used by external clients | External API, Admin UI backend (`admin-service`, UI stays unchanged), ingest, scheduler / capture-agent endpoints, search / engage endpoints used by players, OAI-PMH, LTI, Tobira, static/published media URLs |
| Wire formats exchanged with them | Mediapackage XML, metadata catalogs, ACL formats, OAI-PMH, JSON/XML response shapes |
| Published media URL layout | Players and external hosting depend on it |

**Not part of the contract (free to change, with migration where users are affected):** node-to-node REST, config
files and keys, database schema, filesystem layout, OSGi mechanics. Workflow definitions and encoding profiles
*may* change if a migration is provided; by default they keep their current formats (ADR-0004).

The exact list of external endpoints is a Phase 0 deliverable ([contract/](contract/README.md)).

## 4. Principles

1. **Reuse first.** Prefer copying a module and changing its wiring over rewriting it. Rewrites need a reason in the
   ledger.
2. **Behaviour parity** is verified, not assumed (section 6). Existing unit tests help but are not the oracle.
3. **Stub seams, don't delete them.** Security and tenancy interfaces stay; implementations are stubs (ADR-0008).
4. **Decide the big rocks up front** (ADRs), then fan out.
5. **Keep the door open** for hot-reloading content, database-per-tenant and the later auth layer, without building
   them now.
6. **Small, reviewable changes.** One module (or one concern) per change.

## 5. Architecture summary

Details are in the ADRs; this is the short version.

- **Platform:** Quarkus 3.40 LTS, Java 21, JVM mode, Jakarta namespaces (ADR-0001).
- **Structure:** Maven subprojects per Opencast module (api / impl / remote / workflowoperation …) plus one
  *distribution* subproject per node type, which selects `-impl` vs `-remote` per service in its pom. A build rule
  enforces exactly one implementation per service API (ADR-0002).
- **DI:** OSGi DS → CDI with fixed conversion rules (ADR-0003). In-JVM update handlers stay as interfaces with CDI
  injection of all implementations; there is no cross-node event bus today and none is added (ADR-0007).
- **Config vs content:** Quarkus config for configuration; a `ContentSource` abstraction for user-authored content
  (workflows, encoding profiles, templates, list providers, …), loaded from the filesystem at first, hot-reload-ready
  (ADR-0004).
- **Persistence:** Hibernate ORM, schema owned by Flyway, new schema, no organisation column, one session-factory
  seam for later database-per-tenant (ADR-0005).
- **Multi-node:** keep service registry, job queue, dispatcher election, heartbeat and maintenance mode; registration
  by annotation instead of the OSGi tracker; node-to-node calls over mTLS (ADR-0006).
- **Security / tenancy:** interfaces kept, stubs for one default organisation and one fixed user; the URL→role rules
  are extracted into data now and enforced later (ADR-0008).

## 6. Verification: differential testing

The oracle is **the reference system's observable behaviour**, compared at three levels. Existing unit tests are ported
too and count as a bonus check, not as the definition of correct.

| Level | What is compared | Used for |
|---|---|---|
| L1 Unit / golden | Same inputs through old and new code; golden outputs are recorded from the reference build | Code copied nearly unchanged (mediapackage, dublincore, SMIL, MPEG-7, caption converters, condition parser, ffmpeg command construction, URL signing, ACL evaluation) |
| L2 Service / HTTP | Identical request sequences against reference and new; responses normalised and diffed | Every external endpoint |
| L3 End to end | Same media + workflow through both; compare resulting mediapackage, published elements, index documents, normalised DB state, ffmpeg command lines and probed output properties | Workflows, scheduling, multi-node dispatch |

**Corpus** (no adopter samples are assumed): shipped workflows and profiles from `etc/`, repository test resources and
sample media, scenarios derived from the endpoint inventory, and Admin UI / player flows recorded with browser
automation against the reference (the UI is the main client). The corpus grows **coverage-guided**: the reference runs
under the JaCoCo agent, uncovered code in external-contract paths is listed, and agents write scenarios for it; a human
reviews what stays uncovered.

**Limits:** it only covers what the corpus exercises; media output is not byte-identical (compare command lines and
probed properties); normalisation rules (IDs, timestamps, hosts, ordering) are part of the harness and need review.

A **reference build** (pinned Opencast commit as a reproducible container setup) is the first Phase 0 deliverable.
Design: [harness/README.md](harness/README.md), [reference/README.md](reference/README.md).

## 7. Phases

| Phase | Content | Exit criteria |
|---|---|---|
| **0 Foundations** | Reference build; external-contract inventory; access-matrix extraction; harness skeleton and corpus v0; real Maven skeleton with enforcement rules; `common` ported with stubbed seams; persistence, config/content and registration foundations. Tasks: [tasks/PHASE-0.md](tasks/PHASE-0.md) | Reference runs reproducibly; harness produces a report on at least L1 for `common`; skeleton builds all six distributions; ADRs accepted |
| **1 Vertical slice** | Ingest → workflow → inspect / compose → asset manager → search/publish, on an admin and a worker distribution, including a job dispatched over mTLS | The slice passes L1–L3 differential tests; the hard decisions (multi-node, persistence, config) are proven or revised |
| **2 Playbook** | Written conversion recipe per module kind (api, impl+JPA, REST endpoint, remote proxy, workflow-operation handler, scheduled job, config-bound service) with scripts / OpenRewrite where mechanical | An agent following a playbook ports an unseen module of that kind with only review-level corrections |
| **3 Fan-out** | Port remaining modules by layer and kind, in parallel worktrees, tracked in the ledger. Entangled modules (`admin-service`, `external-api`, `graphql`, `elasticsearch-index`) last, as steered tasks | Every `adapt` / `copy` module is `done` per the definition below |
| **4 Migration** | Tools for DB, files, config, content; differential check by migrating a real old installation | Migrated installation passes the same L2/L3 corpus |
| **5 Hardening** | Coverage gaps, full-system runs, performance sanity, then reinstating auth and tenancy behind the seams | Open items in the ledger and coverage report resolved or accepted |

### Definition of done for a module
1. Builds with the project wrapper, in the target distribution(s).
2. Banned-API check passes: no `org.osgi.*`, `javax.*` (except `javax.sql`, `javax.crypto`, …), Spring, slf4j
   bindings, `commons-lang` 2 / `commons-collections` 3.
3. Original tests ported and passing (or removed with a justification in the ledger).
4. Differential tests for its external-contract surface pass at the applicable levels.
5. Ledger row updated (status, notes); deviations from reference behaviour listed.
6. Review: **deferred** (decided 2026-10-21). A module that passes 1-5 is `done-unreviewed`; it becomes `done` after the
   guided review below. Unreviewed status is visible in the ledger so review debt is never hidden.

### Review (decided 2026-10-21)
Ported code is mostly mechanical edits of existing code and is **not** reviewed line by line. Instead:
- `tools/port-report.py` generates a port-diff report (unchanged / mechanical / residue per module) so only the residue
  needs attention; agents include a residue summary in every module report.
- Human review waits until there is something that runs, then happens as an agent-guided walk through the system and
  the residue (starting with the modules that carry behaviour risk: serviceregistry, asset-manager-impl,
  workflow-service-impl, ingest-service-impl), backed by the differential-test results.
- Decisions listed under "Decisions that stay with humans" are not covered by this deferral: they still go through
  proposal files first.

## 8. Migration

Anything internal may change, so adopters need tools: database (old → new schema), files (layout, if changed), config
(old `etc/*.cfg` → Quarkus config), and user-authored content (only if formats change). Each tool is verified by
migrating a real old installation and running the corpus against the result (Phase 4).

## 9. How agents work here

See [AGENTS.md](AGENTS.md). Parallel agents work in separate worktrees, one module each, never on the same files.
The ledger ([ledger/modules.csv](ledger/modules.csv), generated by `tools/make-ledger.py`) is the shared plan. Agents
write a short proposal instead of deciding anything listed under "Decisions that stay with humans".

### Decisions that stay with humans
Changes to the external contract; any wire-format change; persistence mapping changes; splitting up `common`; the
node-to-node dispatch design; dropping behaviour; a big dependency addition or a real trade-off between alternatives (small
dependencies that are needed to make a module work are recorded, not decided: ADR-0011).

## 10. Risks

- **`common`** (≈37k lines, depended on by 206 modules) gates everything. Port it first and carefully; consider a
  split only with a human decision.
- **Dynamic OSGi behaviour** (services appearing and disappearing at runtime) does not exist in CDI. Each use needs
  checking (`RestServiceTracker`, dynamic references).
- **EclipseLink → Hibernate** query semantics differ in details; differential tests on DB-backed services are
  essential.
- **jboss-xacml** is `javax.xml.bind`-based and unmaintained; needs a spike before `authorization-xacml` is ported.
- **Coverage of the corpus** decides how much the differential tests prove.
- **Quarkus 4** is coming (final planned end of November 2026). We stay on 3.40 LTS and keep an optional canary build.

## 11. Open questions

1. ~~**mTLS on one port.**~~ **Decided 2026-10-15:** single port, `client-auth=request` plus per-path permissions
   for internal endpoints. If the P0-2 inventory shows internal and external traffic on the same paths, internal calls
   move to a dedicated `/internal` prefix. The management interface (a second server and port) cannot host JAX-RS
   resources; using it would mean rewriting internal endpoints as Vert.x routes, so it is not an option. Proven in the P0-10 spike. (ADR-0006)
2. ~~**Hibernate multi-tenancy**~~ **Decided 2026-10-15:** Quarkus supports database-per-tenant (named datasource per
   tenant, `TenantResolver`, Flyway per tenant; the static tenant list needs programmatic connection resolution for
   tenants created at runtime). No spike in Phase 0; keep the seam (one session factory, no organisation column,
   tenant context only through `SecurityService`) and spike when tenancy is picked up. (ADR-0005)
3. ~~**Content formats.**~~ **Decided 2026-10-15:** keep the workflow (YAML) and encoding-profile (properties)
   formats for the prototype. A later change goes through `ContentSource` and ADR-0010 with a migration tool.
   (ADR-0004)
4. ~~**`common` split.**~~ **Decided 2026-10-15:** keep `common` as one subproject and add a package-dependency check
   (ArchUnit-style rules) that records the current package boundaries (`mediapackage` 12.9k lines, `util` 9.3k,
   `serviceregistry` API 5.2k, `security` 4.8k, `job` 3.4k, `db` 1.1k), so a later split is mechanical. Revisit after
   the vertical slice.
5. ~~**Admin UI backend.**~~ **Decided 2026-10-15:** strict parity for **everything** in `admin-service` (the
   `/admin-ng/*` resources: event, series, acl, capture-agents, groups, users, user-settings, themes, playlists,
   resources, statistics, tasks, services, job, server, oc-version, …), with no pruning of endpoints nobody is known to
   call. Caveat: `users`, `groups` and `user-settings` depend on the deferred identity layer (ADR-0008), so parity for
   them can only be reached once that layer exists; until then they return valid-shaped responses from the stubbed
   single user and are tracked as an accepted, temporary deviation.
6. ~~**Ingest distribution.**~~ **Decided 2026-10-15:** include it. Six distributions: admin, adminpresentation,
   allinone, ingest, presentation, worker. The ingest node (ingest-service-impl, smil-impl, termination-state-aws, heavy
   processing, plus remote proxies for scheduler, series, workflow and inspection) doubles as a minimal multi-node
   example for the one-implementation-per-API rule.
7. ~~**Static UIs.**~~ **Decided 2026-10-15:** inside the Quarkus app. Built assets are packaged as
   `META-INF/resources/<path>` in the UI modules (`ui-assets` rows in the ledger); distributions pick which UIs a node
   ships; npm builds stay in Maven. URL paths must match what the UIs and external links expect (recorded in the P0-2
   inventory). `admin`, `editor` and `studio` are git submodules built from their own repositories. Quinoa may be added
   later as a developer convenience.

All seven questions are now answered; only the details noted in the ADRs remain open.

## 12. Decision index

| ADR | Topic | Status |
|---|---|---|
| [0001](decisions/0001-target-platform.md) | Target platform | Accepted |
| [0002](decisions/0002-structure-and-distributions.md) | Project structure and distributions | Accepted (enforcement details proposed) |
| [0003](decisions/0003-dependency-injection.md) | OSGi DS → CDI conversion rules | Accepted (2026-10-21) |
| [0004](decisions/0004-configuration-and-content.md) | Configuration and user-authored content | Accepted (2026-10-21; layout and multi-node content as proposed by P0-9) |
| [0005](decisions/0005-persistence.md) | Persistence (database-per-tenant spike deferred) | Accepted, incl. the P0-8 details (IDs, `Instant`, Flyway placeholders, no `@Lob`; accepted 2026-10-15) |
| [0006](decisions/0006-multi-node.md) | Multi-node coordination and mTLS | Accepted (details proposed) |
| [0007](decisions/0007-events.md) | In-process update events | Accepted (2026-10-21) |
| [0008](decisions/0008-security-and-tenancy-seams.md) | Security and tenancy seams | Accepted (details proposed) |
| [0009](decisions/0009-verification.md) | Verification strategy | Accepted |
| [0010](decisions/0010-compatibility-and-migration.md) | Compatibility scope and migration | Accepted |
| [0011](decisions/0011-dependency-policy.md) | Dependency policy | Accepted (2026-10-21) |
