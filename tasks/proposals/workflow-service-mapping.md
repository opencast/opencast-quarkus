# Proposal: workflow-service-api against workflow-definition-* (D5) and the workflow table mapping

Status: **accepted 2026-12-07** (implemented in Layer 2 and merged; persistence mapping change, SPEC section 9; see "Decisions" at the end).
Decision owner: session L2-C (delegated by phase1-slice.md D5).

## 1. What was decided
**`workflow-service-api` owns all workflow types. `workflow-definition-*` stays, but only as the source of definitions.**

| Module | Before | After |
|---|---|---|
| `workflow-service-api` (new) | - | the original types: `WorkflowDefinition`, `WorkflowOperationDefinition`, `WorkflowStateMapping`, `WorkflowIdentifier`, `RetryStrategy` (JAXB-annotated classes, `YamlWorkflowParser` and `XmlWorkflowParser` unchanged in logic), `WorkflowInstance`, `WorkflowOperationInstance`, `WorkflowIndexData`, `WorkflowService`, handler interfaces and `AbstractWorkflowOperationHandler` |
| `workflow-definition-api` | records `WorkflowDefinition`, `WorkflowOperationDefinition`, `WorkflowStateMapping`, `WorkflowIdentifier` (stand-ins) + `WorkflowDefinitionService` | only `WorkflowDefinitionService`, now returning `org.opencastproject.workflow.api.WorkflowDefinition`; depends on `workflow-service-api` |
| `workflow-definition-impl` | own tree-based YAML parser building the records | no parser of its own: calls `YamlWorkflowParser.parseWorkflowDefinition` of `workflow-service-api`; the `ContentSource` / `ContentChange` bookkeeping, `WorkflowDefinitionConfig` and the content type `workflows` are unchanged |

Why:
* The P0-9 records were explicitly a "minimal stand-in until the workflow API is ported" (their own Javadoc). Everything
  that consumes definitions later (`workflow-service-impl`, ~40 workflow operation handlers, `WorkflowInstance`
  construction, `workflow-condition-parser` users) is written against the `WorkflowDefinition` interface and its
  getters. Keeping two type families would need a converter in every consumer and drift.
* The YAML format stays unchanged *by construction*: the one parser that defined the format is used again. The P0-9 tests
  (fixtures, strict unknown-key rejection, first-duplicate-wins, defaults) pass unchanged against it, and so does the
  corpus test over all shipped `etc/workflows/*.yaml` (run with `-Dopencast.reference.workflows=...`).
* The module dependency direction stays acyclic and follows ADR-0002: `workflow-definition-impl -> workflow-definition-api
  -> workflow-service-api`. `workflow-service-api` knows nothing about content sources; `workflow-service-impl` (layer 5)
  injects `WorkflowDefinitionService` where the old code used `WorkflowDefinitionScanner`.
* Not merged into one module: the service interface belongs to the content-source world (ADR-0004), is tiny, and keeps
  `workflow-service-api` free of `content-api`.

Impact on the external contract: none. YAML format, XML/JSON shapes (JAXB classes unchanged), content type and config keys are as before. API
change for P0-9 consumers: none exist yet outside the two modules (grep: no other user of `org.opencastproject.workflowdefinition`).

## 2. Persistence mapping (ADR-0005)
Entities (kept in the API module, as in the original): `WorkflowInstance` (`oc_workflow`), `WorkflowOperationInstance`
(`oc_workflow_operation`), `WorkflowIndexData` (read-only projection of `oc_workflow`, native query kept). Flyway:
`db/migration/workflow-service/V20.1__workflow_service.sql` (location `db/migration/workflow-service`, version 20 is
this module's number; 10 is the service registry). The `persistence.xml` and `WorkflowServiceDatabaseImpl` (OSGi
component, DB-backed service) are not part of this module: the latter belongs to `workflow-service-impl`.

| Topic | Old | New | Reason |
|---|---|---|---|
| Time | `java.util.Date` + `@Temporal` | `Instant`, `TIMESTAMP WITH TIME ZONE` (`${ts}`) | ADR-0005. Public accessors still return/accept `Date` (callers and the JAXB DTOs are unchanged); `WorkflowServiceDatabase.getWorkflowInstancesForCleanup` takes an `Instant`. |
| `oc_workflow.id` | assigned (= job id) | assigned, no sequence | the id is the id of the job that runs the workflow, set by the workflow service; unchanged. |
| `oc_workflow_operation.id` | `@GeneratedValue` (EclipseLink `SEQUENCE` table) | `oc_workflow_operation_seq`, `allocationSize` 50 | ADR-0005. |
| Organisation | `organization_id` column in `oc_workflow`, filters in 8 named queries | column dropped; `organizationId` is `@Transient` (kept in the API so callers compile, set by the service from the security stub; `null` after a load); `:organizationId` parameters and conditions removed from the named queries | ADR-0005 "no organisation column". Query names unchanged (the two `...OrganizationIndependent` queries are now equal to their siblings). `WorkflowServiceDatabase#getWorkflow(id, orgId)` keeps its signature. |
| `@Lob` (description, if-condition, configuration values) | `@Lob` | `length = 2147483647`, `${text_long}` | ADR-0005 (no `@Lob`). The media package is `length = 16777215`, `${text_medium}` as for the job payload. |
| Enums | ordinal (default) | ordinal, `INTEGER` | kept: `WorkflowIndexData.state` is read as `int` from the same column; a data migration is a plain copy. The `length = 128` on the old enum columns was meaningless and is gone. |
| `WorkflowIndexData` | entity on `oc_workflow` with `organization_id` | same entity/native query without that column, `organizationId` `@Transient` | two entities on one table work in Hibernate; verified. |
| Schema | EclipseLink `create-tables` | Flyway only, Hibernate `validate` | ADR-0005. Indexes, FK constraints and PKs of the `ElementCollection` tables are explicit now (the old ones were implicit). |

Verified on H2 (`WorkflowPersistenceTest`, schema validation against the Flyway script, round trip with operation order
(`@OrderColumn position`), both configuration maps with 100 kB values, all named queries, `:state is null` count, the
index-data native query, sequence ids across more than one allocation block). **Not verified:** PostgreSQL and MariaDB
(the service registry tests run them with Testcontainers; this module has only the H2 profile), in particular the
`(:state is null or w.state = :state)` parameter in `Workflow.getCount` on PostgreSQL, which is a known source of "could
not determine data type" errors; if it fails there, split it into two queries in `workflow-service-impl`.
Migration tool: copy `oc_workflow`, `oc_workflow_operation` (`position` column, ordinal enums), both configuration tables;
drop `organization_id`; start `oc_workflow_operation_seq` above `max(id)`.

## 3. Other behaviour changes in the API
* `AbstractWorkflowOperationHandler.activate(ComponentContext)` becomes `activate(Map<String, ?> properties)` with the same
  keys (`workflow.operation`, `service.description`; the latter is now the constant `SERVICE_DESCRIPTION`); `@Reference`
  on `setServiceRegistry` becomes `@Inject`. How the handlers are discovered (CDI qualifier or annotation) is a decision
  for `workflow-service-impl` and the handler modules.
* `jackson-module-jaxb-annotations` (pulls `javax.xml.bind`, banned) is replaced by
  `jackson-module-jakarta-xmlbind-annotations` (`JakartaXmlBindAnnotationModule`). Same behaviour.
* Pre-existing, untouched: `YamlWorkflowParser.toYaml(WorkflowDefinition)` fails for operations with configurations (the
  configuration serializer writes a field without an object); nothing uses it.

## 4. Open for review
Whether the version number 20 for the Flyway script is acceptable (no registry of module numbers exists), and whether
organisation should instead be restored later as a transient value filled by a tenant resolver (current assumption).

## Decisions (2026-12-07)
Accepted as implemented, on the orchestrator's judgement (the human delegated the remaining review decisions):
* `workflow-service-api` owns all workflow types; `workflow-definition-*` stays as the source of definitions.
* Persistence mapping as in section 2, including the dropped `organization_id` column (transient value from the security stub).
* Flyway version 20 for this module is fine; module numbers are not registered anywhere, so the number is recorded here
  (10: service registry, 20: workflow service).
* To verify: the `(:state is null or w.state = :state)` parameter on PostgreSQL and MariaDB (see section 2). If it fails,
  split the query in `workflow-service-impl`.
