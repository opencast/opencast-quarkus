# Review of the multi-node core (plan and handoff)

**Work in progress.** Started 2026-11-03 at the user's request ("a first potential review with the thing you wrote").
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
| # | Step | Status |
|---|---|---|
| 1 | Run the system and watch a job go admin -> worker | done 2026-11-03 |
| 2a | Decide the registry proposals (`tasks/proposals/l3a-serviceregistry.md` §1-§5) | done: §2, §3, §4, §5 accepted; §1 accepted for now with follow-ups (below) |
| 2b | Check the JSON/XML providers against the golden file | done: shape and fields match; differs in `Content-Type` charset and service list |
| 2c | Decide `tasks/proposals/workflow-service-mapping.md` (workflow types, persistence mapping) | **open**, blocks Layer 5 |
| 3 | Read the port-diff residue of `serviceregistry-impl` (1,184 lines) and `node-client` (91) with the agent | **open** |
| 4 | Go through the known gaps (list below) | **open** |
| 5 | Record findings in `decisions/REVISIT.md` and close the review | in progress (R1-R18 exist) |

## Known gaps (step 4)
Not verified so far: PostgreSQL and MariaDB profiles of the distributions; the remote `enrich` call; the `/files` corpus
replay; JSON/XML fidelity of the other registry endpoints against golden files; CDI wiring in a long-running node beyond
the tests; incident texts in a packaged application (§5). The agreed concurrency test for two updaters of the same job
(§2) is not written yet.

## Follow-ups from the decisions
- §1: try replacing the JSON writer by a Jackson `ObjectMapperCustomizer`; fix the `;charset=UTF-8` suffix; keep the XML
  side as it is (see R1, R2).
- §2: write the concurrency test.

## After the review
1. Layer 5 per `tasks/proposals/phase1-slice.md`: asset-manager-impl, workflow-service-impl, elasticsearch-impl/-index,
   search-service-impl, ingest-service-impl, the workflow operation modules (needs 2c).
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
