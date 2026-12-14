# Working rules for AI agents

Read [SPEC.md](SPEC.md) and the ADRs in [decisions/](decisions/) before starting. If they conflict with what you are
asked to do, say so instead of picking one.

## Basics
- One task = one module (or one concern). Work in your own git worktree/branch; never edit files another running agent
  owns. Check the ledger's `owner` column first and set it when you start.
- The old code is in `old-opencast/` (read-only, fetched at the pinned commit by `tools/fetch-opencast.sh`, see the README,
  "Workspace"). New code goes to `skeleton/` of this repository (it is not connected to the community repository
  `opencast-quarkus`). Never write an absolute path or a path outside this repository into a file.
- Build old Opencast only with `./mvnw` from `old-opencast/` (see `old-opencast/CLAUDE.md`). Use the Maven wrapper for the
  new project too, from its root, with `-pl` for single subprojects.
- Do not push, open pull requests or file issues without asking. Keep changes small and reviewable. Do not commit
  untracked helper files.
- Never run two Maven builds in the same `skeleton/` at once: the `target/` directories collide. Sessions build in their
  own worktree.
- When you find a gap in the process (a stale document, a missing step), fix it right away in these written
  instructions and check the other documents for the same stale fact. Do not add hooks, gates or other enforcement
  tooling unless the human asks for it. `decisions/REVISIT.md` is for deliberate shortcuts, not for defects.

## Porting a module
1. Read its ledger row (`ledger/modules.csv`): action (`copy` / `adapt` / `rewrite` / `defer` / `drop` /
   `ui-assets`; a trailing `?` means proposed and unreviewed, ask before relying on it).
2. Keep logic; change wiring. Apply the conversion rules of ADR-0003 and the relevant playbook, if one exists.
3. Preserve behaviour of the external contract. If you believe a deviation is necessary, stop and write a short
   proposal (what, why, impact on the contract) instead of making it. Behaviour outside the external contract: parity is
   pragmatic. Keep it when that is cheap; otherwise take the simpler route and record the deviation (ledger notes or
   `contract/deviations.md`).
4. Port the existing tests. Add differential tests (harness) for anything on the external contract.
5. Run the definition of done (SPEC section 7, steps 1-5) and update the ledger row: status `done-unreviewed`, notes, deviations. Human review is deferred (SPEC section 7, Review).

## Branches and commits
**Changed 2026-12-14:** there are no phase branches any more. `main` is the only integration branch, ticket work goes on
branches `t-NNNN-slug` cut from `main`, and the end of a milestone is a tag (`ai-rewrite/phase-0-done`); see `tickets/README.md`. The
rest of this section and the merge checklist below still say `phase-N`: read it as `main` until ticket T-0006 rewrites
them.

- **`phase-N` is the integration branch** of a phase (`phase-1` now). It starts from `main`. `main` only moves when a
  phase ends: it is fast-forwarded to `phase-N`, and `phase-N+1` starts from it. Nothing is pushed unless the human says so.
- **A porting session works on its own branch in its own worktree**: branch `layerN-x`, a temporary worktree created from
  the current `phase-N` tip (`session-brief-port.md`); where it lives does not matter and is not recorded. It commits only there.
  **Sessions never commit to `phase-N`.**
- **The orchestrator merges** a session branch into `phase-N` with a merge commit ("Merge layerN-x into phase-N"), only
  after the human's yes (see "Merging a session"). Merged session branches and their worktrees are deleted at the end of the
  phase, with the human's yes.
- **Docs, ledger and process changes** that are not part of a module port (this file, the README, the ledger, the
  register, ADRs) go on their own branch (`docs-...`, `review-...`) cut from `phase-N`, and are merged by the
  orchestrator. A review or investigation with its own artifacts gets a branch the same way.
- **Commits:** one concern per commit, imperative subject that says what changes and, if it fixes something found, how it
  was found ("File repository: 404 responses carry the body of the old REST publisher (found by the corpus replay)"). Do not
  commit untracked helper files.
- **History is rewritten only on branches that were never pushed**, and only when the human asks (for example to reword a
  message). `main` and `phase-1` were pushed on 2026-12-08: do not rewrite them any more. A false history is worse than an untidy one: do not rewrite to hide what happened.

## Merging a session (orchestrator checklist)
The ledger and the README drifted by a whole phase once, because the merge routine lived only in the orchestrator's
head. **A merge is not finished until steps 4-6 are done**; do not start the next session or layer before. At every merge:
1. Merge the session branch (conflicts in `skeleton/pom.xml` and `tools/port-map.csv` are line unions), enable the module
   in the reactor.
2. Build and test: `cd skeleton && ./mvnw -B -Pall-distributions verify`, then `-Pits verify` and
   `-Ptwo-node,all-distributions verify`. Do not claim a module is done on a build that was not run.
3. `python3 -I tools/port-report.py` (port-diff report) and note the residue of the new modules.
4. **Ledger:** `python3 -I tools/check-ledger.py --write`, then run it again without `--write`: it must report no drift.
   Add notes (deviations, old config keys) to the ledger rows from the session's report.
5. **README:** update "Where we are" in `README.md` (phase, layers, next step, verified numbers, date).
6. **Register and proposals:** record the report's revisit candidates in `decisions/REVISIT.md`; update the status of
   proposals that were decided (`tasks/proposals/*.md`, "Decisions" section).
7. Commit these on `phase-N` right after the merge commit, one concern each. They belong to the merge, unlike other docs
   changes (see "Branches and commits").

## Rules that always apply
- Banned in finished modules: `org.osgi.*`, `javax.*` (except JDK ones such as `javax.sql`, `javax.crypto`), Spring,
  slf4j bindings, commons-lang 2, commons-collections 3, Felix, Karaf, CXF, Jersey, c3p0, EclipseLink (ADR-0011).
- Do not delete security or tenancy interfaces; use the stubs (ADR-0008).
- Read configuration through `@ConfigMapping`; read user content through `ContentSource` (ADR-0004).
- Dependencies are pragmatic (ADR-0011): a small dependency or ban-list exemption that is needed to make a module work
  is fine, record it in the report and the ledger notes. Only a big addition or a real trade-off between alternatives goes
  into a proposal. Do not pin versions the Quarkus BOM manages.
- Do not weaken or delete a failing test to make a build pass. Report it.
- Record anything operators will have to change (config keys, paths, formats) in the migration notes as you go.

## Who decides what
- **The orchestrator decides** small and obvious things, and proposals that are not about the external contract or the
  architecture, on its own judgement; it says what it decided. If it is unsure, it decides anyway and records the
  shortcut with its context in `decisions/REVISIT.md`.
- **The human is asked before:** merging a porting session's branch into the phase branch, pushing anything, rewriting
  history, deleting branches or worktrees, and anything that leaves this machine. Real contract or architecture
  trade-offs go to the human as proposals (next section).

## Decisions that stay with humans
See SPEC section 9. For these, write a proposal file in `tasks/proposals/` (what, options, recommendation, impact),
implement your recommendation so that the work can continue (unless it is expensive to undo: then stop), and say so in
your report. The outcome is written into the proposal's "Decisions" section when it is decided.

## Reporting
End each task with: the port-diff residue summary for your module (`python3 tools/port-report.py`, then quote the module's row), what changed, what was verified (and how), what was not verified, deviations from the reference,
follow-ups, and revisit candidates (pragmatic shortcuts we would want to look at again; the orchestrator records them in
[decisions/REVISIT.md](decisions/REVISIT.md)). Do not claim a module is done unless the definition of done was actually run.

Write reports and status answers for a reader who was away for weeks: say what a thing is, not only its id (spell out
`R7`, `§4`, branch and module names the first time), check the real state (`git status`, the files, the processes)
before stating it, and say plainly whether work is still in flight. "Nothing uncommitted" and "nothing in progress" are
different statements. When the human asks where things stand or what something is, answer that first, briefly and in
plain words, from the written state (`README.md`, "Where we are"), before proposing anything.
