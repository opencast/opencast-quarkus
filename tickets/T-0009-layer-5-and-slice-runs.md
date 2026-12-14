---
id: T-0009
title: "Phase 1, Layer 5 and the slice runs"
kind: map
status: waiting
parent: T-0003
depends-on: [T-0005]
owner:
---
## Context
The rest of Phase 1:
- **Layer 5:** the OpenSearch client and index, the asset manager, the workflow service, search, ingest, and the
  workflow operations.
- **Layer 6:** the slice distributions and the differential runs.

The plan is in [`tasks/proposals/phase1-slice.md`](../tasks/proposals/phase1-slice.md), sections 2 and 4, and in the
ledger rows with `slice_layer` L5a to L5c. This ticket is broken into tickets at the end of
[T-0005](T-0005-consolidation/README.md), with the checks that T-0005 introduces.

## Done when
- The slice passes its differential tests (the Phase 1 exit criterion in [T-0003](T-0003-phase-1-vertical-slice.md)).
- Retrospective.

## Outcome
