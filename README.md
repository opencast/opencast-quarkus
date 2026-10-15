# ai-rewrite

Planning and process material for rewriting Opencast on Quarkus with AI agents doing most of the work and humans
steering. Nothing here is Opencast or Quarkus code; the code lives in the `opencast-quarkus` repository (and the old
code in `opencast/`).

| Path | What |
|---|---|
| [SPEC.md](SPEC.md) | The specification: goals, scope, external contract, verification, phases, definition of done, open questions |
| [decisions/](decisions/) | Architecture decision records (ADR-0001 … 0011), with status Accepted / Proposed |
| [AGENTS.md](AGENTS.md) | Working rules for AI agents on this project |
| [tasks/PHASE-0.md](tasks/PHASE-0.md) | Concrete Phase 0 tasks with outputs and acceptance criteria |
| [ledger/](ledger/README.md) | `modules.csv`: one row per Opencast module (generated, then edited by humans and agents) |
| [contract/](contract/README.md) | The external contract inventory (to be produced in Phase 0) |
| [harness/](harness/README.md) | Differential-testing harness design and its (empty) folders |
| [reference/](reference/README.md) | The frozen reference build of the old system |
| [playbooks/](playbooks/README.md) | Per-module-kind conversion recipes (written in Phase 2) |
| [tools/](tools/) | `make-ledger.py`, regenerates the measured ledger columns from the Opencast sources |
| [dependency-analysis.md](dependency-analysis.md) | Background: dependency overview, outdated libraries, Quarkus extension check, 3.40 vs 4.0 |

Reference Opencast checkout: `opencast/` at commit `6c17574425` (2026-10-14, version 22-SNAPSHOT).

## Status

Spec draft v0.2 (open questions answered 2026-10-15). Phase 0 not started. The ledger was seeded with **proposed** actions; none is reviewed yet.
