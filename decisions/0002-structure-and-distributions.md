# ADR-0002: Project structure and distributions

Status: **Accepted** (structure); enforcement rules **proposed**

## Decision
- The project follows `opencast-quarkus/code-samples/project-structure`: a base project at the root, a technical
  `modules/parent`, one Maven subproject per Opencast module under `modules/`, and one **distribution subproject**
  per node type under `distributions/`, selected through Maven profiles.
- Opencast's individual modules (api / impl / remote / workflowoperation / ffmpeg …) largely **remain separate
  subprojects**. Modules that Quarkus makes obsolete are dropped (see the `drop` rows in the ledger).
- A distribution contains no business code. It lists the `-impl` modules of services that run on that node type and
  the `-remote` proxy modules of services it only calls, and carries that distribution's config overrides.
- Distributions: admin, adminpresentation, allinone, ingest, presentation, worker (ingest included, decided
  2026-10-15; the skeleton so far has five). The node-type contents are derived from
  `assemblies/karaf-features/.../feature.xml`.

## Rules (proposed)
1. Modules depend on `-api` subprojects only. Only a distribution depends on `-impl` / `-remote`.
2. **Exactly one** implementation per service API per distribution: a Maven Enforcer rule (or build-time check)
   fails the build if a distribution contains both `X-impl` and `X-remote`, or a consumed API has none.
   (Quarkus also fails at build time on ambiguous beans, as a second line of defence.)
3. Every module jar carries a Jandex index (configured once in the parent POM), otherwise Quarkus does not discover
   its beans.
4. The shared parent defines dependency versions (BOM import), plugin configuration and the banned-dependency list.
5. Test plugin configuration (JaCoCo, surefire) is shared via the parent, in line with the Quarkus examples.

## Consequences
- Which node can run which service is visible in one pom per distribution, replacing `feature.xml`.
- A remote proxy finds its target at runtime through the service registry (ADR-0006), not through the pom.
