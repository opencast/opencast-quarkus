# Phase 1 slice in the ledger

Source: `tasks/proposals/phase1-slice.md` (module list, order, effort). Decisions D1-D8 approved by the human on
2026-10-21, all as recommended, with the instruction to be pragmatic.

## How the slice is marked
`ledger/phases.csv` (hand-edited) is merged by `tools/make-ledger.py` into four generated columns of `modules.csv`:

| Column | Values |
|---|---|
| `phase` | `1` = in the Phase 1 slice (also the Phase 0 modules the slice builds on); `stub` = replaced by a slice-only stub, not ported (see `contract/deviations.md`); empty = not in the slice |
| `slice_layer` | `L0` Phase 0 modules, `L1` APIs, `L2` data and format libraries, `L3` platform services, `L4` worker services and remote proxies, `L5a` OpenSearch client and index, `L5b` admin core, `L5c` workflow operations |
| `order` | port wave, lower first, same number = may run in parallel. 0 done; 1 L1; 2 L2; 3 L3; 4 inspection pair (mTLS milestone); 5 composer/distribution pairs and all L5c modules (L5c only needs L2 to compile); 6 `elasticsearch-impl`; 7 `elasticsearch-index`; 8 L5b |
| `dist` | `A` admin, `W` worker, `A+W` both (slice distributions only; real topology returns in Phase 3) |

Counts: 48 modules to port (L1 19, L2 4, L3 6, L4 6, L5 13), 3 already ported (`common`, `common-jpa-impl`,
`message-broker-api`), 8 stubbed. Query example: `awk -F, '$4==1' ledger/modules.csv`, or load the CSV and filter on `phase`.
Edit `phases.csv` to change membership, then run `python3 -I tools/make-ledger.py ../opencast` from `ai-rewrite/`.

## Decisions D1-D8 (approved 2026-10-21)
| # | Decision | Ledger / consequence |
|---|---|---|
| D1 | Real OpenSearch in the slice | `elasticsearch-impl/-index` ported (`opensearch-java`, confined to `elasticsearch-impl`); Dev Services for OpenSearch |
| D2 | `kernel` is split, not ported as a module | per-package fate below |
| D3 | Worker carries `distribution-service-download` in the slice | differs from Karaf topology, `contract/deviations.md` D-03; real topology in Phase 3 |
| D4 | Stub `authorization-manager`, `userdirectory`, series, scheduler | slice-only, `contract/deviations.md` |
| D5 | One owner session decides `workflow-service-api` vs `workflow-definition-*` | note on the `workflow-service-api` row; human reviews the mapping |
| D6 | Move the `asset-manager-impl` types used by `asset-manager-workflowoperation` into `asset-manager-api` | note on that row, do it before porting the operation |
| D7 | Slice workflow without `series` and scheduler is the corpus basis | `defaults, inspect, encode, image, tag, publish-engage, snapshot, cleanup`; full `fast`/`publish` in Phase 3 |
| D8 | `quarkus-quartz` allowed for cleanup/snapshot jobs | `workspace-impl`, `working-file-repository-service-impl`, `workflow-service-impl`, `asset-manager-impl`; confirm in ADR-0011 |

Action changes: `serviceregistry` `adapt?` -> `rewrite?`; `kernel` `adapt?` -> `defer?` (security part), the dropped packages
are listed below. Both still carry `?` (not reviewed by a human as ledger values).

## Per-package fate of `kernel` (`org.opencastproject.kernel.*`, 54 files)
| Package | Files | Fate | Where it goes |
|---|---|---|---|
| `bundleinfo` | 13 | drop | OSGi bundle info; Quarkus build info / `quarkus-smallrye-health` |
| `filter.https`, `filter.proxy` | 4 | drop (slice) | proxy/https handling by `quarkus.http.proxy.*` configuration |
| `http` (`SharedHttpContext`) | 1 | drop | OSGi HTTP whiteboard |
| `config` | 1 | drop | package-info only, replaced by `@ConfigMapping` (ADR-0004) |
| `scanner` (`AbstractScanner`, `AbstractBufferScanner`) | 2 | drop | replaced by `ContentSource` (ADR-0004) |
| `rest` (`RestPublisher`, `JsonpFilter`, `CleanSessionsFilter`, `CurrentJobFilter`) | 4 | split | `RestPublisher` dropped (annotation registration in `serviceregistry`); `CurrentJobFilter` moves to `serviceregistry` (current-job header); `JsonpFilter` only if an external endpoint needs it (check in the slice); `CleanSessionsFilter` dropped (no Spring session) |
| `mail` (`SmtpService`, `BaseSmtpService`, `EmailAddress`) | 3 | defer | waits for the notification operations (outside the slice) |
| `security` (`SecurityServiceSpringImpl`, filters, entry points, password encoder, LTI, OAuth, remember-me) | 19 | defer / stub | `security-stub` (Phase 0) in the slice; identity layer later (ADR-0008) |
| `security` (`OrganizationDirectoryServiceImpl`, `OrganizationEndpoint`, `OrganizationFilter`), `security.persistence` | 6 | stub | `StubOrganizationDirectoryService` in `security-stub`; real organisation handling with tenancy |
| `security` (`TrustedHttpClientImpl`, `RemoteUserAndOrganizationFilter`, `SystemTokenRememberMe*`) | 5 | rewrite | mTLS client and node identity in `serviceregistry` / ADR-0006 (P0-10 spike `mtls-spike`) |
| root (`package-info`) | 1 | drop | |

The numbers are file counts of the reference; the three `security` rows overlap with the 22+3 files of that package and are
indicative, the owner of the slice distribution refines them when `serviceregistry` is ported.

## Already ported (Phase 0)
Subprojects in `skeleton/modules`; ledger status is on the rows named, the others have no Opencast module of their own.

| Subproject | Ledger row | State |
|---|---|---|
| `common` | `common` | in-review (P0-7). One subproject, CDI wiring, TrueZIP replaced, 291+ tests, 165 L1 golden cases; deviations in its README |
| `common-jpa-impl` | `common-jpa-impl` | in-review (P0-7). JpaJob parent/root mapping fixed |
| `security-stub` | none (new, ADR-0008) | P0-7. Stubs for `SecurityService`, `OrganizationDirectoryService`, `UserDirectoryService`/`RoleDirectoryService`, `AuthorizationService`, all `@DefaultBean`; replaced by `authorization-xacml` in the slice |
| `persistence` | none (replaces `db`, `DBSession` in `common`) | P0-8. Hibernate/Agroal/Flyway seam: `DBSession`, `DBSessionFactory`, `DefaultDBSessionFactory` |
| `serviceregistry-impl` | `serviceregistry` | PARTIAL (P0-8): entities, `ServiceRegistryRepository`, `DispatchLeaseManager`, Flyway V10.1; tests green on H2, PostgreSQL, MariaDB (ADR-0005 details accepted 2026-10-15). Registry, dispatcher, REST, remote base, incidents still to do |
| `content-api`, `content-impl` | none (new, ADR-0004) | P0-9. `ContentSource` with directory backend, `ContentWatcher`, CDI change events |
| `workflow-definition-api`, `workflow-definition-impl` | none (new; overlaps `workflow-service-api`, D5) | P0-9. YAML workflow parser, `WorkflowDefinitionServiceImpl`, restart tests A/B, event path test, operator config layout test (`tasks/proposals/config-layout.md`, still a proposal) |
| `message-broker-api` | `message-broker-api` | P0-7, `blocked`: outside the reactor until `dublincore` and `workspace-api` exist |
| `mtls-spike` | none (not a product module) | P0-10. Spike result recorded in ADR-0006 (internal routes, `NodeRoleAugmentor`, `InternalEndpointsMtlsTest`, `NodeToNodeIT`) |

Evidence: `skeleton/modules/*/README.md`, ADR-0005/0006, `tasks/PHASE-0.md`, `tasks/proposals/`. Test results were not re-run
for this ledger update.
