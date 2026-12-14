---
id: T-0012
title: "Phase 4: migration"
kind: map
status: waiting
parent: T-0001
depends-on: [T-0011]
owner:
---
## Context
`SPEC.md` section 7 and ADR-0010: tools that migrate an old installation's database, files, configuration and content.
They are checked differentially by migrating a real old installation. The knowledge these tools need is collected while
porting, as entries with `visible-to: operators` in [`differences/`](../differences/README.md).

## Done when
- `SPEC.md` section 7: a migrated installation passes the same L2/L3 corpus.
- Retrospective.

## Outcome
