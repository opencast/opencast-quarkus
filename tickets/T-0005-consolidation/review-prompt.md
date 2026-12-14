# Prompt: review of the approach (for a fresh session)

Point a new session at this file ("follow tasks/review-approach-prompt.md"). Suggested: the strongest model, high or
xhigh effort for the first report, lower effort for the discussion afterwards. Work on the branch `review-approach`
(cut from `phase-1`); do not commit to `phase-1`.

---

## Context
This repo (ai-rewrite, branch phase-1) is an AI-driven rewrite of Opencast (OSGi/Karaf) to Quarkus 3.40 / Java 21.
Agents do most of the work, humans steer. The old Opencast is a frozen, read-only reference (fetch it with
`tools/fetch-opencast.sh` if you need to read old sources). The prototype rule is: keep the external contract (REST
APIs, wire formats, published media URLs, used by the unchanged Admin UI, players and external clients), change
everything internal. Correctness is defined by differential testing against the reference build (`harness/`, a corpus
of 46 scenarios, golden files), not by ported unit tests.

State: Phase 0 (foundations) is done; Phase 1 (vertical slice) Layers 1-4 are done and merged (38 modules
"done-unreviewed", 62 Maven modules, about 1,950 tests, an admin node and a worker node dispatching jobs over mTLS).
Layer 5 (asset manager, workflow service, search/index, ingest, workflow operations) is next. Phases 2-5 (playbooks,
fan-out of the remaining modules, migration, hardening) are planned. We are at a natural stopping point and I want a
sanity check before continuing.

## What I want
A critical review of the APPROACH, not a line-by-line code review. Is what we are doing sound? Where is it likely to
fail or mislead us? What should change before we go on? Do not modify any files.

## How to work
1. Orient first: `README.md` ("Where we are"), `AGENTS.md`, `SPEC.md`, `decisions/` (ADR-0001..0011 and `REVISIT.md`
   R1-R20), `ledger/` (`modules.csv`, `phase1.md`), `tasks/` (proposals, `review-multinode-core.md`), `contract/`,
   `harness/README.md` and `harness/corpus/README.md`, `reference/README.md`, and `git log` (about 95 commits) to see
   how the work actually evolved. Then sample the real code under `skeleton/` in the riskiest places
   (serviceregistry-impl, node-client, the workflow-service mapping, the JSON/XML providers) and check the claims in
   the docs against it.
2. Verify, do not just read: you may run read-only commands (git, grep, `tools/port-report.py`,
   `tools/check-ledger.py` without `--write`). Do not start long builds, Docker or the two-node setup unless a
   specific question needs it, and say so first.
3. Separate clearly what you verified, what you infer, and what you could not check.

## Questions I especially care about
- **Strategy:** is "copy modules and change the wiring" (reuse first) holding up as the ledger and the REVISIT
  register fill with pragmatic shortcuts? Is the phase order right (migration in Phase 4, auth and tenancy stubbed
  until Phase 5, human code review deferred until something runs end to end, R18)? What does "done-unreviewed"
  really tell us?
- **Verification:** how much does a green corpus replay prove? What is not covered (see `harness/corpus/README.md`:
  series and theme details, wizard steps, one tab, etc.)? How much do the normalisation and comparison rules (ignored
  fields, status/type-only comparisons, charset suffix removed, the documented deviations in
  `contract/deviations.md`) weaken it? Is the corpus coverage-guided in practice or only on paper? Do tests risk
  being written to match the new output?
- **AI-rewrite failure modes:** plausible but wrong behaviour, drift between sessions, docs and ledger claiming more
  than the code does, review debt piling up, over-engineering of process (AGENTS.md checklists, ledgers, proposals)
  relative to the code produced, and over-trust in agent self reports.
- **Architecture:** the multi-node core (dispatcher, registry, lease-based push dispatch, mTLS, config entities
  synced between nodes) was ported and also partly redesigned. Is that the right call, and are the "unverified
  parts" (R17) the dangerous ones? Is stubbing security/tenancy behind seams realistic, or will it bite later? Are
  the ADRs (Hibernate/Flyway, in-JVM events only, ContentSource, one implementation per service enforced by the
  build) sound and consistent with what the code does?
- **Maintainability:** could humans own this codebase afterwards? Is a Python harness (R15) fine? Is the repo layout
  (about 8k files in `skeleton/`) and tooling proportionate?
- **Alternatives:** what would a skeptical senior engineer propose instead (incremental migration of Opencast in
  place, a smaller slice, a different split of work between humans and agents)? Is the rewrite worth finishing at
  the current pace and quality? Use the project's own numbers (commits, modules done, effort per layer) to estimate
  where it is heading.

## Output
- A concise report: what the project is and how it works (your reconstruction, so I can check you understood it),
  then findings ordered by importance, each with evidence (files, commits, numbers) and your confidence.
- A verdict: continue as is / continue with changes / rethink, and a prioritised list of what to do before starting
  Layer 5.
- End with the 3-4 questions you most need me to answer. After that I will discuss it with you, so be ready to defend
  or revise findings with evidence.
