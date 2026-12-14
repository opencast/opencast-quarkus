---
id: T-0013
title: "Phase 5: hardening, authentication and tenancy"
kind: map
status: waiting
parent: T-0001
depends-on: [T-0012]
owner:
---
## Context
`SPEC.md` section 7: close the coverage gaps, run the full system, check performance, then bring back authentication
and tenancy behind the seams of ADR-0008. Prototypes for the auth layer exist at various stages; none was ready to be
integrated on 2026-12-14. Node identity and passing the user between nodes may be decided earlier (a design question
from [T-0005](T-0005-consolidation/README.md)).

## Done when
- `SPEC.md` section 7: the open items in the ledger and the coverage report are resolved or accepted.
- Retrospective.

## Outcome
