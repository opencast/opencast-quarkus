---
id: T-0008
title: Decide what to move over, and in which order
kind: decision
status: ready
parent: T-0007
owner:
---
## Context
The candidate sources, with their sizes on 2026-12-14:

| Source | What it holds | Size |
|---|---|---|
| [`T-0005-consolidation/review-2026-12-14.md`](T-0005-consolidation/review-2026-12-14.md) | the review of the approach and the discussion after it | 10 findings, open questions |
| [`decisions/REVISIT.md`](../decisions/REVISIT.md) | shortcuts to look at again | 20 entries (R1-R20) |
| [`contract/deviations.md`](../contract/deviations.md) | accepted deviations from the reference | 9 entries (D-01 to D-09) |
| [`tasks/proposals/`](../tasks/proposals/) | decisions that were proposed to humans | 10 files; several headers still say "needs a human decision" while later sections or ADRs record a decision |
| [`tasks/`](../tasks/), the other files | `PHASE-0.md` (the Phase 0 task list, done); `review-multinode-core.md` (plan and handoff of the first review, with its open gaps); `session-brief-port.md` (the porting brief, rewritten by T-0006) | 3 files |
| [`ledger/phase1.md`](../ledger/phase1.md) | the Phase 1 decisions D1-D8 and the fate of `kernel` | 8 decisions, 1 table |
| [`decisions/`](../decisions/) | the ADRs | 11; could be a map ticket of its own, with one session per ADR |
| [`harness/corpus/README.md`](../harness/corpus/README.md) | behaviour of the reference that the corpus records as it is | 12 rows |
| [`harness/normalizers/`](../harness/normalizers/README.md), [`harness/corpus/INDEX.md`](../harness/corpus/INDEX.md) | normalisation rules | 10 global, 38 scenario-local |
| [`ledger/modules.csv`](../ledger/modules.csv), `notes` column | notes per module | 38 ported rows, 29 of them still with the seeded note |
| [`contract/classification.csv`](../contract/classification.csv) | endpoint classifications marked for human review | 9 rows |
| `skeleton/modules/*/README.md` | old-to-new config keys, deviations per module | 8 READMEs |

The agent's recommendation for the order:
1. The review: it motivated all of this and holds the most open decisions.
2. `REVISIT.md`.
3. The deviations together with D1-D8.
4. The proposals.
5. The ADRs, as a map ticket of their own.
6. The reference's bugs and the normalisation rules. They become `inherited` entries and checks.
7. The ledger notes, the classification rows and the module READMEs. These are mostly operator-visible entries for the
   migration notes; an agent can prepare them alone, and a human only confirms them.

## Done when
The human has decided:
- which sources are walked through;
- in which order;
- grouped into which sessions.

For each session there is a walkthrough ticket (`ready`, parent T-0007), and for whatever an agent may prepare alone,
a work ticket.

## Outcome
