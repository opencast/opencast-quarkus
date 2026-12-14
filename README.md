# ai-rewrite

Rewriting Opencast on Quarkus with AI agents doing most of the work and humans steering: the plan and process material,
and the new code (`skeleton/`, one Maven project). The old Opencast (the porting source, read-only) is fetched into `old-opencast/` by `tools/fetch-opencast.sh`.
The history is on the community repository `opencast/opencast-quarkus` as the branch `ai-rewrite/main` (first pushed
on 2026-12-08 with an unrelated history) and the milestone tags `ai-rewrite/*` (for example `ai-rewrite/phase-0-done`);
the branch `ai-rewrite/phase-1` was removed on 2026-12-14, when phase branches were given up. The repository's `main`
and its other branches are untouched, and nothing is merged into them. The prototype of that repository
was the starting point of `skeleton/`.

| Path | What |
|---|---|
| [SPEC.md](SPEC.md) | The specification: goals, scope, external contract, verification, phases, definition of done, open questions |
| [decisions/](decisions/) | Architecture decision records (ADR-0001 … 0011), with status Accepted / Proposed |
| [AGENTS.md](AGENTS.md) | Working rules for AI agents on this project |
| [skeleton/](skeleton/README.md) | **The new code**: Maven project (`./mvnw`), modules, the six distributions, how to run two nodes |
| [tasks/](tasks/) | `PHASE-0.md` (done), `session-brief-port.md` (brief of every porting session), `proposals/` (decisions that need a human, with their outcome), `review-multinode-core.md` (state of the first review) |
| [decisions/REVISIT.md](decisions/REVISIT.md) | The register of pragmatic shortcuts to look at again (R1, R2, ...), with context |
| [ledger/](ledger/README.md) | `modules.csv`: one row per Opencast module (generated, then edited by humans and agents) |
| [contract/](contract/README.md) | The external contract inventory (endpoints, access matrix, formats, accepted deviations) |
| [harness/](harness/README.md) | The differential-testing harness, its corpus (46 scenarios) and the recorded golden files |
| [reference/](reference/README.md) | The frozen reference build of the old system |
| [playbooks/](playbooks/README.md) | Per-module-kind conversion recipes (written in Phase 2) |
| [tools/](tools/) | `make-ledger.py` (regenerates the measured ledger columns), `check-ledger.py` (ledger against the reactor), `port-report.py` (port-diff report) and the generators of the contract files |
| [dependency-analysis.md](dependency-analysis.md) | Background: dependency overview, outdated libraries, Quarkus extension check, 3.40 vs 4.0 |

Reference Opencast checkout: `opencast/` at commit `6c17574425` (2026-10-14, version 22-SNAPSHOT).

## Workspace
This repository is self-contained: it assumes nothing about the folder it sits in.
- **Needed on the machine:** Java 21, Docker (the database tests and the reference build), `ffmpeg`, `python3`, `git`.
- **The old Opencast:** run `tools/fetch-opencast.sh` once. It fetches exactly the commit the project is pinned to
  (`OC_COMMIT` in `reference/versions.env`, nothing to choose or type) into `old-opencast/` (git-ignored, read-only). The tools
  that read the old sources (`tools/make-*.py`, `tools/port-report.py`, `harness/corpus-src`) look only there and stop with
  a message if it is missing or at another commit. A worktree uses the one of the main checkout.
- **Worktrees** for porting sessions are temporary; they live wherever the session starts them, and no file records where.

## Where we are

*Last updated 2026-12-14. Update this section at every merge (AGENTS.md, "Merging a session").*

- **Phase 0 (foundations): done** (2026-10-26): reference build, contract inventory, harness and corpus, skeleton,
  persistence/config/mTLS foundations.
- **Phase 1 (vertical slice), Layers 1-4: done** (38 ledger modules, status
  `done-unreviewed`): APIs, data and format libraries, the platform services (service registry with dispatcher, node
  security and client over mTLS, workspace, file repository) and the worker services with their remote proxies
  (inspection, composer, distribution). An admin node and a worker node run as two processes and dispatch jobs over mTLS.
- **Verified 2026-12-07:** reactor build 62 modules / 1,952 tests, integration and two-node tests pass, the two nodes
  also run on PostgreSQL and MariaDB (`skeleton/scripts/check-two-nodes.sh`).
- **Corpus (2026-12-10):** replayed on a fresh reference, 45 of 46 scenarios passed in a full run; the 46th (a race in
  `workflow-admin-tasks`) was fixed afterwards and passes in single replays, a full re-run is still to do. The browser
  recorder runs on Playwright; what the recordings do not capture is in `harness/corpus/README.md`.
- **Next: the consolidation** ([`tickets/T-0005-consolidation/`](tickets/T-0005-consolidation/README.md)), which came out of
  a review of the approach on 2026-12-14. Work is now organised as tickets ([`tickets/README.md`](tickets/README.md)). After
  the consolidation comes Layer 5 (asset manager, workflow service, OpenSearch client and index, search, ingest, workflow
  operations; ticket T-0009).
- **Deferred on purpose:** the human code review (until something runs end to end; `decisions/REVISIT.md` R18), the
  Admin UI and the rest of the API surface (Phase 3).
- **Branches (since 2026-12-14):** no phase branches any more. `main` is the only integration branch, ticket work goes on
  branches `t-NNNN-slug`, and milestones are tags (`ai-rewrite/phase-0-done` marks the end of Phase 0).

**New here?** Read, in this order: [AGENTS.md](AGENTS.md) (rules, branches, merging), [SPEC.md](SPEC.md) sections 1-7,
[ledger/phase1.md](ledger/phase1.md), [decisions/REVISIT.md](decisions/REVISIT.md), `skeleton/README.md`. Then pick a
`todo` row of the ledger in the current layer and follow AGENTS.md ("Porting a module").
