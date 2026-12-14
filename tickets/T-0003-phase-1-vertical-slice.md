---
id: T-0003
title: "Phase 1: vertical slice"
kind: map
status: in-progress
parent: T-0001
owner:
---
## Context
Ingest, workflow, inspect and compose, asset manager, search and publishing, on an admin and a worker distribution,
including a job dispatched over mTLS. The plan with module list, order and decisions D1-D8 is in
[`tasks/proposals/phase1-slice.md`](../tasks/proposals/phase1-slice.md) and [`ledger/phase1.md`](../ledger/phase1.md).

The end of Phase 1 is marked with the tag `ai-rewrite/phase-1-done` on `main`. There are no phase branches since 2026-12-14.

## Done when
- `SPEC.md` section 7: the slice passes the differential tests at L1-L3 against the reference; the hard decisions
  (multi-node, persistence, config) are proven or revised.
- Retrospective.

As of 2026-12-14 the instruments for the first point are incomplete: few recorded scenarios can run against the slice,
and L3 is not implemented (review in [T-0005](T-0005-consolidation/README.md), finding 1).

## Outcome
