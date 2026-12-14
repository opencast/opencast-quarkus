---
id: T-0001
title: Opencast on Quarkus
kind: map
status: in-progress
owner:
---
## Context
Replace the OSGi/Karaf runtime of Opencast with Quarkus. What external clients rely on stays the same: REST APIs, wire
formats, published media URLs. As much existing code as makes sense is kept; internals change where that helps, with
migration tools for adopters. The goal is a replacement for Opencast, with demos and prototypes along the way. The north
star for everything we publish is the Opencast community, adopters and developers alike.

- Specification: [`SPEC.md`](../SPEC.md) (goals, scope, external contract, verification, phases).
- Architecture decisions: [`decisions/`](../decisions/).
- Module map: [`ledger/modules.csv`](../ledger/modules.csv).

The children are the phases of `SPEC.md` section 7.

## Done when
Phase 5 is done: the new system can replace Opencast for adopters, migration tools exist, and authentication and tenancy
are back.

## Outcome
