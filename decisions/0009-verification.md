# ADR-0009: Verification strategy

Status: **Accepted**

## Decision
Behaviour parity with the old system is established by **differential testing against a frozen reference**, at three
levels (unit / golden, service / HTTP, end to end), as described in the spec (section 6) and in
[../harness/README.md](../harness/README.md). The existing unit tests are ported and kept, but they are not treated as
the single source of truth, because they are not comprehensive enough.

## Components
- **Reference build:** a pinned Opencast commit, built and run reproducibly in containers together with its
  dependencies (database, OpenSearch). It runs with the JaCoCo agent when coverage is measured.
- **Corpus:** no adopter samples are assumed. Sources: shipped workflows and profiles, repository test resources,
  scenarios generated from the endpoint inventory, and browser-recorded flows of the Admin UI and players against the
  reference. Grown coverage-guided.
- **Normalisers:** IDs, timestamps, host names, ordering, generated file names. Each rule is reviewed and documented.
- **Reports:** per scenario diff, per endpoint and per module pass / fail, reference coverage by external-contract path.

## Consequences
- Every module's definition of done includes passing its differential tests where an external-contract surface exists.
- Differences are either fixed or recorded in the ledger as accepted deviations (with a human decision).
- Internal interfaces that changed on purpose (node-to-node REST, DB schema) are compared through the external
  surface and through golden files at L1, not directly.
