# Phase 0: Foundations

Goal: everything the later phases depend on is decided, reproducible or measured. Tasks are ordered by dependency;
those with the same number can run in parallel.

## P0-1 Reference build  *(first, blocks the harness)*
- **Do:** produce a reproducible setup of the old system at commit `6c17574425`: build, container image(s) or compose
  file, database and OpenSearch, start / stop / health scripts. Base it on the recipe in `opencast/CLAUDE.md` and the
  compose files in `opencast/docs/scripts/devel-dependency-containers/`. Add a variant that runs under the JaCoCo agent.
- **Note:** `modules/admin`, `modules/editor` and `modules/studio` are **git submodules**
  (opencast/admin-interface, opencast/editor, opencast/studio, branch `develop`) and are **empty in the current
  checkout**. The reference needs them initialised (and pinned to a commit) to include the Admin UI, which the
  recorded UI flows in P0-6 depend on. Record their commits in `reference/`.
- **Output:** `reference/` (scripts, README with exact commands); a smoke test that ingests a small media file and waits
  for the `fast` workflow to finish.
- **Accept:** a fresh clone can bring the reference up and pass the smoke test with documented commands.

## P0-2 External-contract inventory  *(parallel with P0-1)*
- **Do:** list every REST resource class and endpoint (about 170 `@Path` classes; most in `admin-service`,
  `external-api`, `userdirectory`, `kernel`, `serviceregistry`, `oaipmh`, `asset-manager-impl`, …). Classify each:
  `external` (used by the unchanged UIs and clients), `internal` (node to node), or `unknown`. Add non-HTTP external
  items: published-media URL layout, mediapackage / catalog / ACL formats.
- **Sources:** the External API docs, the Admin UI and player sources, the OpenAPI definitions in the runtime-info UI,
  `docs/`.
- **Output:** `contract/endpoints.yaml`, `contract/formats.md`, a list of `unknown`s for human review.
- **Accept:** a human has reviewed the `unknown`s; every ledger row with REST resources has its endpoints classified.

## P0-3 Access-matrix extraction  *(parallel)*
- **Do:** convert the `intercept-url` rules (and roles) in `opencast/etc/security/mh_default_org.xml` into
  `contract/access-matrix.yaml`. Do not enforce it (ADR-0008).
- **Accept:** rule count matches the XML (about 300); a script regenerates the file; spot checks by a human.

## P0-4 Maven skeleton  *(parallel)*
- **Do:** turn `opencast-quarkus/code-samples/project-structure` into the real project skeleton: root, parent with BOM
  import (Quarkus 3.40.x), Jandex, shared test plugin configuration, banned-dependency enforcement, the
  one-implementation-per-API rule (ADR-0002), and distribution subprojects for all six node types (admin,
  adminpresentation, allinone, ingest, presentation, worker).
- **Accept:** all distributions build with the wrapper; the enforcement rules fail on a deliberately broken example.

## P0-5 Harness skeleton  *(after P0-1)*
- **Do:** implement the first version of the harness as designed in `harness/README.md`: scenario format, runner for L2
  (HTTP), normalisers, diff report, golden-file recorder for L1, JaCoCo collection from the reference.
- **Accept:** one scenario (reference ingest + `GET` of the event through the API) is recorded and replayed against
  the reference itself with an empty diff; a deliberate change produces a readable diff.

## P0-6 Corpus v0  *(after P0-5)*
- **Do:** scenarios from the shipped workflows, repository test resources, endpoint inventory, and browser-recorded
  Admin UI / player flows on the reference. Produce the first coverage report of the external-contract paths.
- **Accept:** corpus runs end to end on the reference; coverage report lists uncovered external-contract code.

## P0-7 Seams and `common`  *(after P0-4)*
- **Do:** port `common` (and `common-jpa-impl`, `message-broker-api`) with jakarta and CDI conversion as **one
  subproject** (decided; no split now); add a package-dependency check that records today's package boundaries;
  create the stub module for security / tenancy (ADR-0008).
- **Accept:** `common` builds in the skeleton; its L1 golden tests (mediapackage, dublincore-like utilities, ACL
  parsing …) pass against the reference recordings; stubs satisfy every `SecurityService` / organisation caller; the
  package check passes and documents the package graph.

## P0-8 Persistence foundation  *(after P0-4)*
- **Do:** Hibernate + Agroal + Flyway setup, Dev Services, the session-factory seam (database-per-tenant spike is
  deferred, see ADR-0005); port `serviceregistry` entities as the first real mapping; decide ID strategy.
- **Accept:** a service-registry integration test passes on H2 and one of MariaDB / PostgreSQL.

## P0-9 Config and content foundation  *(after P0-4)*
- **Do:** implement `ContentSource` with the directory backend and the CDI change events; the config mapping
  conventions and an example service; settle the operator config layout (ADR-0004 open questions).
- **Accept:** one content type (workflows) and one config-mapped service work end to end; a changed workflow file is
  visible after restart, and the event path is covered by a test even if the watcher is not enabled.

## P0-10 mTLS spike  *(after P0-4)*
- **Do:** two Quarkus instances, one calling the other with client certificates; test the options for internal-only
  endpoints on the shared port (ADR-0006 open question); dev-certificate generation for Dev Services / tests.
- **Accept:** the chosen option is written into ADR-0006 and demonstrated by a test. Add a test that fails if any
  endpoint classified `internal` in the P0-2 inventory is reachable without a valid client certificate.

## P0-11 jboss-xacml spike  *(parallel)*
- **Do:** check whether `jboss-xacml` can work with jakarta JAXB, or what the replacement for `XACMLUtils` looks like,
  keeping the ACL format.
- **Accept:** recommendation written as a proposal in `tasks/proposals/`.

## Exit
All ADRs are Accepted or have a dated decision pending; open questions in the spec are answered or consciously
deferred; the slice for Phase 1 is chosen and its module list is in the ledger.
