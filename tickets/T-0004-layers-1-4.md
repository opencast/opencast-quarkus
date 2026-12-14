---
id: T-0004
title: "Phase 1, Layers 1-4: APIs, data libraries, platform services, worker services"
kind: map
status: done
parent: T-0003
owner:
---
## Context
Layers 1-4 of [`tasks/proposals/phase1-slice.md`](../tasks/proposals/phase1-slice.md): 19 API modules, 4 data and format
libraries, 6 platform services (service registry with dispatcher, node security and node client over mTLS, workspace,
working file repository, list providers, SMIL), 6 worker services and remote proxies (inspection, composer, download
distribution), and the admin and worker distributions.

## Done when
The modules are ported per `SPEC.md` section 7 ("Definition of done"), and an admin node and a worker node dispatch a job
over mTLS.

## Outcome
Ported before tickets existed; this ticket was created and closed in the review session of 2026-12-14. 38 ledger
modules have status `done-unreviewed`, including `common`, `common-jpa-impl` and `message-broker-api` from Phase 0. The
admin and worker nodes run as two processes and dispatch jobs over mTLS (`TwoNodeInspectionIT`).

Verified on 2026-12-07 (`README.md`, "Where we are"): reactor build with 62 modules and 1,952 tests; the integration
and two-node tests; the two nodes on PostgreSQL and MariaDB. 977 of those tests are dynamic tests of the `mtls-spike`
module, not product code.

Not done, carried on in [T-0005](T-0005-consolidation/README.md):
- `done-unreviewed` is set by `tools/check-ledger.py` from the reactor's module list alone.
- The human review was deferred (`decisions/REVISIT.md` R18).
- Little differential evidence: on 2026-12-14, 26 of the corpus's 1,131 HTTP steps addressed paths that the new system
  serves.

The commits of 2026-10-26/27 were made in bulk. By the dates in the documents, the work ran from about 2026-10-21 to
2026-11-03, plus checks on 2026-12-07.
