# Working rules for AI agents

Read [SPEC.md](SPEC.md) and the ADRs in [decisions/](decisions/) before starting. If they conflict with what you are
asked to do, say so instead of picking one.

## Basics
- One task = one module (or one concern). Work in your own git worktree/branch; never edit files another running agent
  owns. Check the ledger's `owner` column first and set it when you start.
- Old code is in `opencast/` (read-only for this project). New code goes to the `opencast-quarkus` repository.
- Build old Opencast only with `./mvnw` from `opencast/` (see `opencast/CLAUDE.md`). Use the Maven wrapper for the
  new project too, from its root, with `-pl` for single subprojects.
- Do not push, open pull requests or file issues without asking. Keep changes small and reviewable. Do not commit
  untracked helper files.

## Porting a module
1. Read its ledger row (`ledger/modules.csv`): action (`copy` / `adapt` / `rewrite` / `defer` / `drop` /
   `ui-assets`; a trailing `?` means proposed and unreviewed, ask before relying on it).
2. Keep logic; change wiring. Apply the conversion rules of ADR-0003 and the relevant playbook, if one exists.
3. Preserve behaviour of the external contract. If you believe a deviation is necessary, stop and write a short
   proposal (what, why, impact on the contract) instead of making it.
4. Port the existing tests. Add differential tests (harness) for anything on the external contract.
5. Run the definition of done (SPEC section 7, steps 1-5) and update the ledger row: status `done-unreviewed`, notes, deviations. Human review is deferred (SPEC section 7, Review).

## Rules that always apply
- Banned in finished modules: `org.osgi.*`, `javax.*` (except JDK ones such as `javax.sql`, `javax.crypto`), Spring,
  slf4j bindings, commons-lang 2, commons-collections 3, Felix, Karaf, CXF, Jersey, c3p0, EclipseLink (ADR-0011).
- Do not delete security or tenancy interfaces; use the stubs (ADR-0008).
- Read configuration through `@ConfigMapping`; read user content through `ContentSource` (ADR-0004).
- No new dependencies without a human decision. Do not pin versions the Quarkus BOM manages.
- Do not weaken or delete a failing test to make a build pass. Report it.
- Record anything operators will have to change (config keys, paths, formats) in the migration notes as you go.

## Decisions that stay with humans
See SPEC section 9. For these, write a proposal file in `tasks/proposals/` (what, options, recommendation, impact) and
stop.

## Reporting
End each task with: the port-diff residue summary for your module (`python3 tools/port-report.py`, then quote the module's row), what changed, what was verified (and how), what was not verified, deviations from the reference,
follow-ups, and revisit candidates (pragmatic shortcuts we would want to look at again; the orchestrator records them in
[decisions/REVISIT.md](decisions/REVISIT.md)). Do not claim a module is done unless the definition of done was actually run.
