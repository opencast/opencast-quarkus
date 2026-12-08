# Standard brief for a module-porting session

Applies to every Phase 1 porting session (Layers 1-6). The session prompt names the modules and adds specifics; this file
holds what is the same every time. If the two conflict, the session prompt wins.

## Read first
`AGENTS.md`, `SPEC.md` (sections 5-7), `decisions/0001-0008`, `0011`, `tasks/proposals/phase1-slice.md` (your layer and
the decisions D1-D8), `contract/endpoints.yaml` (external/internal classification, `internal_path` aliases),
`skeleton/modules/README.md`, `skeleton/modules/config-conventions.md`, and how earlier modules were ported
(`common`, `persistence`, `serviceregistry-impl`, `workflow-service-api`).

## Setup
Work in your own git worktree, branched off the current `phase-1` tip. It is temporary: put it anywhere outside the
repository folder (the orchestrator may name a place) and never write its path into a file:

    git worktree add <path-of-your-choice> -b <branch>      # from the main checkout, on phase-1

Build only from `<worktree>/skeleton`, with `./mvnw -B -pl modules/<module> -am verify`. Use `verify`, never `install`
(`~/.m2` is shared between sessions). Add each new subproject to the `<modules>` list in `skeleton/pom.xml`, one line
each (other sessions add lines too; the merge conflict is trivial). Add mapping rows for your modules to
`tools/port-map.csv` and run `python3 tools/port-report.py` from the root of your worktree (the tools find the old Opencast of the main checkout themselves).

## Porting rules
- Reuse first: keep logic, change wiring (jakarta, no OSGi, CDI per ADR-0003, `@ConfigMapping` per ADR-0004,
  `ContentSource` for user-authored content). Rewrites need a reason in the report.
- The old code is read-only: `old-opencast/modules` of the main checkout (fetch it with `tools/fetch-opencast.sh` if it
  is missing; do not copy it into your worktree).
- Port the existing unit tests and test resources. Add golden/L1 cases for format logic where cheap; add L2 corpus
  scenarios (`harness/corpus-src`) only if your module serves external endpoints and the corpus lacks them.
- Endpoints: external paths stay unchanged; node-to-node calls use the `/internal/<path>` alias recorded as
  `internal_path` in `contract/endpoints.yaml` (ADR-0006).
- Do not copy a module that is not ported yet. If you need one, say so; keep your module out of the `<modules>` list
  if it cannot build, and state why in the report.
- Dependencies and the ban list (ADR-0011): be pragmatic. A small dependency or exemption that is needed to make the
  module work is fine: record it in the report. Only a big addition, or a real trade-off between alternatives, goes
  into a `tasks/proposals/` file.
- Decisions that stay with humans (SPEC section 9: external contract, wire formats, persistence mapping changes,
  node-to-node dispatch design, dropping behaviour): write `tasks/proposals/<topic>.md` (what, options, recommendation,
  impact), implement your recommendation, and mention it in the report.
- Do not edit `ledger/modules.csv`, `SPEC.md`, ADRs or other sessions' modules (list any unavoidable edit in the
  report). Put ledger notes (status `done-unreviewed`, deviations, old config keys and files, dynamic-OSGi uses and what
  replaced them) in the report.

## Finish
Commit on your branch in your worktree when the module builds and its tests pass (`git -C <worktree> ...`); do not push
and do not merge. Report per `AGENTS.md`: what changed, verification (command and result), what was not verified,
deviations from the reference, the port-diff residue summary for your modules, follow-ups, and **revisit candidates**
(pragmatic shortcuts you took that we would want to look at again, with context: they go into `decisions/REVISIT.md`). Say clearly which modules are
not in the reactor and why.
