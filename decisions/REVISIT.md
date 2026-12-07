# Revisit register

Decisions and shortcuts of the port that work today but that we probably want to look at again. This is not a bug list
and not an ADR: an ADR says what the architecture is, a proposal says what was chosen and why. This file collects the
**things we knowingly did the pragmatic way** (the port keeps behaviour and changes as little code as possible), with
enough context to understand them months later, and says what "better" would look like and when to look.

Maintenance: the orchestrator adds an entry when a decision or a pragmatic shortcut is made, and porting sessions list
candidates in their report (`tasks/session-brief-port.md`, "Finish"). Close an entry by marking it **done** with the
date and a link, do not delete it. Status: `open`, `watch` (only matters if the trigger happens), `done`.

Started 2026-11-03, filled retroactively from ADRs, proposals and the work of Phase 0 and Phase 1 (Layers 1-4).

| # | Topic | Status | Revisit when |
|---|---|---|---|
| R1 | Own XML/JSON providers (`rest-support`) | open | JSON/XML formats are reviewed, or the wire classes are cleaned up |
| R2 | JSON and XML both served | watch | external clients are known |
| R3 | No security or tenancy | open | before any production use |
| R4 | In-process events | watch | a feature needs cross-node events |
| R5 | Push dispatch with a lease | watch | scaling or latency problems of the dispatcher |
| R6 | Job version by hand (Hibernate vs EclipseLink) | open | a concurrency test exists; Hibernate mapping review |
| R7 | Config entities kept in sync between nodes | open | when workflows etc. are run on several nodes |
| R8 | Dev CA and Python TLS strictness | open | whenever the dev certificates are touched |
| R9 | Own XACML reader/writer | watch | the ACL format changes |
| R10 | `javax.cache` and test-scope `javax` exemptions | watch | Quarkus or Hibernate drop them |
| R11 | Incident texts via class path scan | open | first packaged distribution |
| R12 | `/internal` paths and the `/nop` deviation | watch | a path inventory change |
| R13 | workflow-service-api owns all workflow types | watch | module cleanup after the port |
| R14 | Two dispatch HTTP clients | open | next cleanup of `serviceregistry-impl` |
| R15 | Harness in Python | watch | the harness should run in the Maven build |
| R16 | Intermittent dispatcher test | open | next time the test fails, or now |
| R17 | Unverified parts of the multi-node core | open | before Layer 5 |
| R18 | Review of ported code deferred | open | see the review walkthrough |

---

## R1 Own XML/JSON providers (`rest-support`)
- **What:** `skeleton/modules/rest-support` (about 300 lines): an XML writer/reader with one JAXB context per
  `@XmlRootElement` class, a JSON writer (Jackson with the JAXB-annotations module that wraps the root element, as the
  old Jettison-style provider did), and exception mappers (Opencast's `NotFoundException` -> 404, `UnauthorizedException`
  -> 401).
- **Why:** the stock Quarkus modules fail or change the format. `quarkus-rest-jaxb` builds one shared JAXB context and
  fails on our API classes (duplicate XML type names, interface-typed fields). `quarkus-rest-jackson` writes
  `{"registrations":[...]}` instead of `{"services":{"service":[...]}}`. Clients and the golden files expect the old shape.
- **Impact today:** by a scan of declared return types, 11 of 275 external endpoints (usertracking, capture-admin) and
  9 of 49 internal ones (registry, organisation, roles, users) return JAXB classes directly; most external endpoints
  build their JSON/XML with their own serializers. See `tasks/proposals/l3a-serviceregistry.md` §1.
- **Better would be:** (a) fix the wire classes (unique XML type names, no interface fields) and use
  `quarkus-rest-jaxb`; (b) replace the JSON writer by an `ObjectMapperCustomizer` with the JAXB module; (c) drop one of the
  two formats where no client needs it (R2). Known smaller difference: `Content-Type` carries `;charset=UTF-8`, the
  reference does not (fix in Quarkus REST config or the providers).
- **Verified:** 5 steps of `info-service-registry` replayed against the running admin node: same shape, only the charset
  and the service list differ (2026-11-03).

## R2 JSON and XML both served
- **What:** many Opencast resources offer `.json` and `.xml` variants of the same data; the port keeps both.
- **Why:** the external contract is not fully known (ADR-0010; "preserve behaviour when it is easy"). Dropping one is a
  behaviour change.
- **Better would be:** find out which variant the Admin UI, the player, the capture agents and the External API clients use
  (the harness corpus and JaCoCo coverage can show it) and remove the unused one, so R1 shrinks to one format.

## R3 No security or tenancy
- **What:** ADR-0008: security and organisation are stubs (single organisation, one fixed user, no enforcement; the
  access matrix `contract/access-matrix.yaml` is extracted but not applied; no organisation column in the tables, ADR-0005).
  Node-to-node traffic is protected by mTLS only (ADR-0006).
- **Why:** keeps the port small and the differential tests simple; security was declared out of scope for the first rewrite.
- **Better would be:** a real security layer (Quarkus security with the old roles and the access matrix) and tenancy,
  decided before anything is exposed. Database-per-tenant is a deferred spike (ADR-0005).

## R4 In-process events
- **What:** ADR-0007: events (the old OSGi EventAdmin/service callbacks) become in-process CDI events.
- **Why:** user decision: change as little code as possible; refactoring is not part of the port.
- **Better would be:** if a feature needs events across nodes, a real message mechanism. Related: the old
  `message-broker-api` (enabled in the reactor, no broker implementation yet).

## R5 Push dispatch with a lease
- **What:** one node holds a lease row and dispatches jobs with `POST /internal/<path>/dispatch`; liveness by HEAD
  heartbeat (ADR-0006 as accepted; decision confirmed 2026-11-03, `tasks/proposals/l3a-serviceregistry.md` §4).
- **Better would be (alternative):** pull: workers claim jobs from the table with `SKIP LOCKED`. Removes the dispatch
  endpoints of all 28 job producers, the lease and the heartbeat traffic; costs polling latency and changes the fairness
  semantics.

## R6 Job version by hand (Hibernate vs EclipseLink)
- **What:** `JpaJob.version` starts at 1 because it is visible in the job XML and a ported test expects it. A stale
  `updateJob` is refused by an explicit version comparison in `ServiceRegistryJpaImpl.updateInternal`, since Hibernate
  ignores the version copied from the client (EclipseLink compared it). Accepted 2026-11-03.
- **Open:** add the agreed concurrency test (two updaters of the same job). Better: use Hibernate's own locking
  (`LockModeType.OPTIMISTIC`) once the version in the XML is not part of the contract.

## R7 Config entities kept in sync between nodes
- **What:** user's note (2026-10-15): "some configuration entities need to be in sync between nodes, workflows for
  example, which is why they live in the database as well". ADR-0004 splits configuration (`@ConfigMapping`) from content
  (`ContentSource`, directory backend, e.g. workflows); the port reads workflows from files per node.
- **Open:** how several nodes see the same definitions (database copy, shared directory, or events); not needed for the
  one-node-per-role setup, will matter with several admin nodes. To be looked at when Layer 5 (workflow-service-impl) runs.

## R8 Dev CA and Python TLS strictness
- **What:** the development CA of the nodes has no Subject Key Identifier; Python 3.13 (the harness) rejects it. Worked
  around by `OC_CA_FILE` in `harness/ocharness/httpclient.py`, which relaxes only the strict-X.509 flag (2026-11-03).
- **Better would be:** add the extension to the dev CA generator and drop the relaxation.

## R9 Own XACML reader/writer
- **What:** `authorization-xacml` is a rewrite (about 150 lines of plain JDK XML, no JAXB) instead of `jboss-xacml`
  (needs `javax.xml.bind`). Output is byte-identical to the old code in 25 checks (`tasks/proposals/xacml.md`, accepted
  2026-10-15).
- **Revisit:** only if the ACL format changes or full XACML evaluation is wanted (the old code never used the PDP).

## R10 `javax.cache` and test-scope `javax` exemptions
- **What:** `javax.cache:cache-api` is exempted from the banned-dependency rule (Hibernate needs `hibernate-jcache`),
  plus `javax.inject` and `javax.annotation-api` in test scope (`tasks/proposals/javax-cache.md`,
  `test-scope-javax.md`; "if we need it we need it").
- **Revisit:** if a Quarkus/Hibernate version removes the need. The ban list is a checkpoint, not a goal (ADR-0011).

## R11 Incident texts via class path scan
- **What:** `IncidentServiceImpl` lists the `incident-l10n` directories of the class path at startup. Misses resources
  in jars without directory entries. Accepted 2026-11-03.
- **Open:** verify in the packaged application; alternative is a build step that collects the files.

## R12 `/internal` paths and the `/nop` deviation
- **What:** all node-to-node endpoints live below `/internal/<path>` on the single mTLS port (ADR-0006, user decision).
  Exception: the no-op job producer is at `/internal/nop` where the inventory says `/nop/nop`, because the dispatcher
  calls `<path>/dispatch` below `/internal`. `Job.url` points to `/internal/services/job/<id>.xml`.
- **Better would be:** update `contract/endpoints.yaml` so the alias is recorded; nothing else.

## R13 workflow-service-api owns all workflow types
- **What:** the P0-9 stand-in records in `workflow-definition-api` were replaced by the original types in
  `workflow-service-api`; `workflow-definition-*` remains as the source of definitions only
  (`tasks/proposals/workflow-service-mapping.md`, awaiting sign-off, persistence mapping change).
- **Better would be:** merge the three modules if the split proves useless after Layer 5.

## R14 Two dispatch HTTP clients
- **What:** `JdkDispatchHttpClient` (`@DefaultBean`, plain JDK) still exists next to `NodeDispatchHttpClient` (mTLS client
  of `node-client`) in `serviceregistry-impl`; the latter wins when `node-client` is on the class path.
- **Better would be:** remove the default once all distributions have `node-client`.

## R15 Harness in Python
- **What:** the differential harness is Python (stdlib) for runner and comparator (`tasks/proposals/harness-tooling.md`).
- **Revisit:** if it should run inside the Maven build of the new project (then Java with the JSON library of the module
  under test). The JaCoCo CLI jar is not pinned by checksum yet; neither is the OpenSearch image tag (`reference/README.md`).

## R16 Intermittent dispatcher test
- **What:** `ServiceRegistryJpaImplTestPostgresTest.testIgnoreHostsInPriorityList` (line 252) failed once in a full `-Pits`
  run under load and passed three times alone and on re-run (2026-11-03).
- **Open:** probably a timing race in the test; find out before it hides a real dispatcher issue.

## R17 Unverified parts of the multi-node core
- **What (2026-11-03):** PostgreSQL and MariaDB profiles of the distributions, the remote `enrich` call, the `/files`
  corpus replay, CDI wiring in a long-running node beyond the tests, JSON/XML fidelity of the other registry endpoints.
- **Open:** cover before Layer 5 builds on it.

## R18 Review of ported code deferred
- **What:** user decision: no line-by-line human review of ported code; review starts when something runs, as an
  agent-guided walkthrough backed by the port-diff report (`tools/port-report.py`) and the differential tests.
  First walkthrough started 2026-11-03 (job run, proposals §1-§5; the reading of `serviceregistry-impl` and
  `node-client` residue follows).
- **Residue at last run:** 94% unchanged, 2% mechanical, 4% residue (64,688 code lines); biggest: serviceregistry-impl
  (1,184 lines), workspace-impl (369), authorization-xacml (214, intentional rewrite).
