---
id: T-0011
title: "Phase 3: fan-out"
kind: map
status: waiting
parent: T-0001
depends-on: [T-0010]
owner:
---
## Context
`SPEC.md` section 7: port the remaining modules by layer and kind, in parallel, tracked in the ledger. The entangled
modules come last: `admin-service`, `external-api`, `graphql`, `elasticsearch-index`. This phase brings the Admin UI
backend (`/admin-ng`) and the External API (`/api`), which most of the recorded scenarios need. The slice-only
shortcuts of Phase 1 are removed here (series, scheduler, URL signing, the real node topology; `contract/deviations.md`).
This ticket is broken down when Phase 2 ends.

## Done when
- `SPEC.md` section 7: every module marked `adapt` or `copy` is done.
- Retrospective.

## Outcome
