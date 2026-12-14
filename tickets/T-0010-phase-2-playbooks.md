---
id: T-0010
title: "Phase 2: playbooks"
kind: map
status: waiting
parent: T-0001
depends-on: [T-0003]
owner:
---
## Context
`SPEC.md` section 7: a written conversion recipe for each kind of module (API, implementation with JPA, REST endpoint,
remote proxy, workflow operation handler, scheduled job, config-bound service), with scripts or OpenRewrite recipes
where the work is mechanical. The planned list is in [`playbooks/README.md`](../playbooks/README.md). This ticket is
broken down when Phase 1 ends.

## Done when
- `SPEC.md` section 7: an agent that follows a playbook ports an unseen module of that kind with only review-level
  corrections.
- Retrospective.

## Outcome
