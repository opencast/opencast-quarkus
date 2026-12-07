# Review of the multi-node core (plan and handoff)

**Layer 1-4 checks finished 2026-12-07; the code reading (step 4) is deferred.** Started 2026-11-03 at the user's request ("a first potential review with the thing you wrote").
This file is the plan and the handoff for that review. It is ephemeral: when the review is finished, promote the findings
to `decisions/REVISIT.md` and the proposals, then drop this file. Branch: `review-multinode-core` (cut from `phase-1` at
`ac8247d`).

## What is being reviewed
The multi-node core of Phase 1, Layers 1-4: service registry and dispatcher, node security and node client (mTLS),
workspace and file repository, the inspection/composer/distribution services with their remote proxies, and the admin
and worker distributions that run them as two JVM processes. Not a line-by-line code review (user decision: ported code
is reviewed agent-guided, once something runs, backed by the port-diff report and the differential tests).

## State at 2026-11-03 (last full verification)
- Reactor `./mvnw -B -Pall-distributions verify` (from `skeleton/`): 62 modules, 1,931 tests, 0 failures.
- `-Pits verify`: 5/5, after one intermittent failure of `ServiceRegistryJpaImplTestPostgresTest.testIgnoreHostsInPriorityList`
  (line 252), which passed on three reruns (R16 in the register).
- `-Ptwo-node,all-distributions verify`: `TwoNodeInspectionIT` 4/4.
- Run by hand: an inspection job submitted on the admin node was dispatched to the worker over mTLS and finished with the
  right track metadata; the node endpoints answer 401 without a node certificate and 200 with one.
- The nodes are **not** running now. Start with `scripts/run-two-nodes.sh -d` from `skeleton/` (admin 8443, worker 8444,
  logs and certificates in `skeleton/target/two-nodes`), stop with `scripts/run-two-nodes.sh stop`. The curl walkthrough is
  in `skeleton/README.md`, "Two nodes on one machine". Needs Java 21 and ffmpeg/ffprobe.

## Steps
Direction change 2026-12-07 (user): forget the human review for now; the orchestrator finishes the layer, checks
everything it wanted to check, and decides the remaining questions on its own judgement (anything uncertain goes into
`decisions/REVISIT.md`). Human review of the code comes later (R18).

| # | Step | Status |
|---|---|---|
| 1 | Run the system and watch a job go admin -> worker | done 2026-11-03 |
| 2a | Registry proposals (`tasks/proposals/l3a-serviceregistry.md` §1-§5) | done, recorded in the proposal file |
| 2b | JSON/XML providers against the golden file | done: same shape; charset suffix accepted as deviation D-09 |
| 2c | Workflow-service mapping (`tasks/proposals/workflow-service-mapping.md`) | done 2026-12-07: accepted, verified on PostgreSQL and MariaDB |
| 3 | Known gaps (below) | done 2026-12-07 except what R17 still lists |
| 4 | Read the port-diff residue of `serviceregistry-impl` and `node-client` | **deferred to the human review** (R18) |
| 5 | Record findings | done: R1, R6, R13, R17, R19 updated or added |

## Known gaps: what was checked on 2026-12-07
- Distributions on PostgreSQL 18 and MariaDB 11: `skeleton/scripts/check-two-nodes.sh` passes (jobs, enrich, registry
  endpoints, upload); the node is started with `OC_NODE_OPTS="-Dquarkus.profile=postgresql|mariadb -Dquarkus.datasource.jdbc.url=..."`
  (build with `-Dquarkus.profile=...` first).
- Remote enrich call: works (new `/dev/enrich` in `dev-tools`).
- `/files` and registry scenarios of the corpus replayed against the node: match, after fixing the 404 body of the file
  repository.
- Concurrency test for stale job updates: written (`JobTest`), passes on H2, PostgreSQL and MariaDB.
- Incident texts in the packaged application: work.
- Found and fixed on the way: Quarkus default body and form limits (HTTP 413 for uploads above 10 MB, R19).
- Still open: see R17 (extended script on PostgreSQL/MariaDB, a long-running node under load).

## After the review
1. Layer 5 per `tasks/proposals/phase1-slice.md`: asset-manager-impl, workflow-service-impl, elasticsearch-impl/-index,
   search-service-impl, ingest-service-impl, the workflow operation modules (the workflow mapping is decided).
2. Housekeeping: delete the 16 merged `layerN-x` branches and their worktrees under `ai-rewrite-wt/`; at the end of
   Phase 1 fast-forward `main` to `phase-1` and start `phase-2` from it (the Phase 0 pattern).
3. Decide what the leftover `opencast-quarkus-skeleton` worktree (the P0-4 branch of the community repo) should become.

## Standing rules
- The user decides merges, commits to `phase-1`, and anything outward-facing. Nothing is pushed.
- Porting sessions work in their own worktree and branch and never commit to `phase-1`; the orchestrator merges after the
  user's yes.
- Small, obvious decisions are made and mentioned, not asked about; real contract or architecture decisions go to the user
  (`SPEC.md` section 9).
- Pragmatic dependencies are allowed and recorded (ADR-0011); decisions worth revisiting go into `decisions/REVISIT.md`.
