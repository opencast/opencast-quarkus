# Working rules for AI agents

Read [SPEC.md](SPEC.md) and the ADRs in [decisions/](decisions/) before starting. If they conflict with what you are
asked to do, say so instead of picking one.

## Basics
- One task = one module (or one concern). Work in your own git worktree/branch; never edit files another running agent
  owns. Check the ledger's `owner` column first and set it when you start.
- Old code is in `../opencast` (read-only for this project). New code goes to `skeleton/` of this repository (it is not
  connected to the community repository `opencast-quarkus`).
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

## Branches and commits
- **`phase-N` is the integration branch** of a phase (`phase-1` now). It starts from `main`. `main` only moves when a
  phase ends: it is fast-forwarded to `phase-N`, and `phase-N+1` starts from it. Nothing is pushed unless the human says so.
- **A porting session works on its own branch in its own worktree**: branch `layerN-x`, worktree
  `../ai-rewrite-wt/<short-name>`, created from the current `phase-N` tip (`session-brief-port.md`). It commits only there.
  **Sessions never commit to `phase-N`.**
- **The orchestrator merges** a session branch into `phase-N` with a merge commit ("Merge layerN-x into phase-N"), only
  after the human's yes (see "Merging a session"). Merged session branches and their worktrees are deleted at the end of the
  phase, with the human's yes.
- **Docs, ledger and process changes** that are not part of a module port (this file, the README, the ledger, the
  register, ADRs) go on their own branch (`docs-...`, `review-...`) cut from `phase-N`, and are merged by the
  orchestrator. A review or investigation with its own artifacts gets a branch the same way.
- **Commits:** one concern per commit, imperative subject that says what changes and, if it fixes something found, how it
  was found ("File repository: 404 responses carry the body of the old REST publisher (found by the corpus replay)"). Do not
  commit untracked helper files or IDE folders (`.idea/` is ignored globally on the user's machine).
- **History is rewritten only on branches that were never pushed**, and only when the human asks (for example to reword a
  message). A false history is worse than an untidy one: do not rewrite to hide what happened.

## Merging a session (orchestrator checklist)
The ledger and the README drifted by a whole phase once, because the merge routine lived only in the orchestrator's head and
nothing checked it. Now a commit hook enforces the core of it: on a `phase-*` branch, a commit that changes
`skeleton/pom.xml` (a module enters the reactor, which is what a merge does) is refused unless the ledger matches the
reactor (`tools/check-ledger.py`) and `README.md` is part of the commit (`tools/check-progress.sh`, run by
`.githooks/pre-commit` and `.githooks/pre-merge-commit`). Turn the hooks on once per clone with
`git config core.hooksPath .githooks` (worktrees share it). Merge with `git merge --no-ff --no-commit <branch>`, do the
steps below in the working tree, then `git commit`. At **every** merge:
1. Merge the session branch (conflicts in `skeleton/pom.xml` and `tools/port-map.csv` are line unions), enable the module
   in the reactor.
2. Build and test: `cd skeleton && ./mvnw -B -Pall-distributions verify`, then `-Pits verify` and
   `-Ptwo-node,all-distributions verify`. Do not claim a module is done on a build that was not run.
3. `python3 -I tools/port-report.py` (port-diff report) and note the residue of the new modules.
4. **`python3 -I tools/check-ledger.py --write`**, then run it again without `--write`: it must report no drift (the hook
   insists). Add notes
   (deviations, old config keys) to the ledger rows from the session's report.
5. **Update "Where we are" in `README.md`** (phase, layers, next step, verified numbers, date).
6. **Record the report's revisit candidates** in `decisions/REVISIT.md`; update the status of proposals that were decided
   (`tasks/proposals/*.md`, "Decisions" section).
7. Commit: the merge commit carries the ledger and README updates (the hook checks them); the register and proposal
   updates may follow as separate commits on `phase-N`. They belong to the merge, unlike other docs changes (see
   "Branches and commits").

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
