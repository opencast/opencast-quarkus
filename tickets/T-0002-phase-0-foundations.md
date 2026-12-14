---
id: T-0002
title: "Phase 0: foundations"
kind: map
status: done
parent: T-0001
owner:
---
## Context
`SPEC.md` section 7: reference build, external-contract inventory, access matrix, harness and corpus v0, Maven skeleton
with enforcement rules, `common` ported with stubbed seams, persistence, config/content and registration foundations.
Task list: [`tasks/PHASE-0.md`](../tasks/PHASE-0.md).

## Done when
`SPEC.md` section 7: the reference runs reproducibly; the harness produces a report on at least L1 for `common`; the
skeleton builds all six distributions; the ADRs are accepted.

## Outcome
Done on 2026-10-26 (before tickets existed). Results: [`reference/`](../reference/README.md),
[`contract/`](../contract/README.md), [`harness/`](../harness/README.md), the foundation modules in
[`skeleton/`](../skeleton/README.md), ADR-0001 to ADR-0011. No retrospective was held. Four of the six distributions
are still empty shells (three dependencies each).
