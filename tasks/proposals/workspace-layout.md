# Proposal: workspace layout (where the old Opencast and the worktrees live)

Status: **proposal**, decision needed from a human (it changes how everyone sets this repository up).

## 1. Problem
The repository works on one machine because it silently assumes the layout of that machine: a parent folder that contains
this repo, a checkout of the old Opencast called `opencast`, and a folder for session worktrees. Nothing says so, the
assumptions are spelled four different ways, and two of them are absolute paths of one user. Someone on another machine,
or this repo living in a folder of another repository, cannot tell what to provide.

## 2. Inventory: what needs something outside the repo
The old Opencast source checkout (read-only, pinned in `reference/versions.env` as `OC_COMMIT`) is used by exactly these:

| Consumer | How it finds the checkout today | Anchor |
|---|---|---|
| `tools/make-ledger.py`, `make-endpoints.py`, `make-access-matrix.py` | first command-line argument (docs say `../opencast`) | the shell's current directory |
| `tools/port-report.py` | `--opencast`, default `<parent of repo>/opencast` | the repo location |
| `harness/corpus-src/info.py`, `search.py` | hardcoded `/Users/elan/Projects/quarkus/opencast` | absolute |
| `YamlWorkflowParserTest` (workflow-definition-impl) | system property `opencast.reference.workflows`, default `../../../../opencast/etc/workflows`; skipped if missing | the module directory |
| prose: README, AGENTS, ledger README, `ledger/phase1.md`, `tools/access-matrix-notes.md` | `../opencast` | "the repo root", unstated |

Session worktrees: `AGENTS.md` says `../ai-rewrite-wt/<name>`; `tasks/session-brief-port.md` has absolute `/Users/elan/...`
commands. Everything else (reference build, harness, golden recorders, Maven, the ITs) is relative to the repository itself
and does not need anything outside it. The reference build clones the old sources itself inside the container build.

## 3. Requirements
Works for another person on another machine; works when the repo sits in a subfolder of another repository; one place
defines the layout, no tool guesses its own; a missing piece produces an error that says what to do; no heavy machinery
(decision of 2026-12-08: process fixes go into written instructions first).

## 4. Options
- **A. Convention only.** Document "put the old Opencast next to the repo, call it `opencast`". Cheapest, but it stays
  brittle (the folder name and the parent are assumptions), and it breaks when the repo is nested.
- **B. One setting.** The layout is described by two environment variables, resolved the same way everywhere, with a
  git-ignored `workspace.env` for people who do not want to export them each time. Tools read the setting, never a path.
- **C. A setup script** that clones the old Opencast at the pinned commit and creates worktrees. Convenient, but the old
  repository is large, many people already have a checkout, and it is machinery to maintain.
- **D. Workspace inside the repository.** Default locations below a git-ignored `.workspace/` in the repo, so nothing is
  assumed about the parent folder. Precedent: `reference/work/` and `harness/work/` are already git-ignored work areas
  inside the repo.

## 5. Recommendation: B with D as the default, plus a read-only check, plus A in the docs
**Settings** (two, both optional):
- `OPENCAST_SRC`: the old Opencast checkout. Default `<repo>/.workspace/opencast`.
- `OC_WORKTREES`: the folder for session worktrees. Default `<repo>/.workspace/wt`.

**Resolution order:** environment variable, then `workspace.env` at the repo root (git-ignored; `workspace.env.example` is
committed), then the default. A person who already has the old Opencast elsewhere sets one line; nobody has to move
anything. On this machine: `OPENCAST_SRC=/Users/elan/Projects/quarkus/opencast` and
`OC_WORKTREES=/Users/elan/Projects/quarkus/ai-rewrite-wt` in `workspace.env` (not committed).

**One implementation per language, all with the same rule:** `tools/workspace.py` (stdlib; imported by the Python tools,
and used by `harness/corpus-src`), `tools/workspace.sh` (sourced by shell scripts), and for the Java test a Maven property
in the parent POM that passes `OPENCAST_SRC` through as the existing system property. The three make-* scripts and
`port-report.py` take the path from the setting when no argument is given.

**Errors that help:** when a consumer needs the checkout and it is missing: "The old Opencast checkout is not at
`<resolved path>`. Set `OPENCAST_SRC` or clone it: `git clone <url> <path> && git -C <path> checkout <OC_COMMIT>`".

**`tools/workspace check`** (read-only, writes nothing): prints the resolved locations, checks that the old checkout exists
and is at `OC_COMMIT` (from `reference/versions.env`, the single pin), that Java 21, `python3`, `git`, Docker and `ffmpeg`
are present, and says which of the repository's commands need which. Run first by anyone new and at the start of an
agent session.

**Documentation:**
- README: a "Workspace" section: what has to exist, the two settings, the default layout, the one `git clone` command, the
  `check` command.
- `AGENTS.md`: "Never write an absolute or sibling path into a file. Locations come from the workspace settings."
- `session-brief-port.md`: placeholders (`$OC_WORKTREES`, `$OPENCAST_SRC`) instead of absolute paths; the orchestrator fills
  the actual values into the session prompt.
- The five prose mentions of `../opencast` point to the README section.

## 6. Not recommended now
- **A clone/setup script (C)** and a **worktree helper**: both are one documented `git` command, and the old repository is
  large and often already present. Add them when someone asks.
- Hooks or gates that enforce the layout (decision of 2026-12-08).
- Rewriting history to remove the three old absolute paths: the leakage is a path name only; fix the files going forward.

## 7. Effort and verification
About half a day. Verify on a clean clone in another folder, with the old checkout somewhere else (set only through
`OPENCAST_SRC`) and worktrees via `OC_WORKTREES`: run the three make-* scripts, `port-report.py`, the two corpus generators
and the workflow test (it must run, not skip), and check that `git grep '/Users/'` finds nothing of ours.

## 8. Decisions needed
1. Default location of the old checkout: inside the repo (`.workspace/`, recommended, self-contained) or a sibling of the
   repo (the current habit, but it assumes the parent folder).
2. Include `tools/workspace check`? (recommended; read-only)
3. Include clone/setup helpers? (recommended: no, document the command)
