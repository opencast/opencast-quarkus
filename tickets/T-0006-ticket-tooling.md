---
id: T-0006
title: "Ticket tooling: tickets.py, /next, AGENTS.md"
kind: work
status: ready
parent: T-0005
owner:
---
## Context
[`tickets/README.md`](README.md) and [`differences/README.md`](../differences/README.md) describe the new workflow. This
ticket makes it cheap to follow.

1. **`tools/tickets.py`**: Python 3, standard library only, like the other tools. It prints and writes nothing, except
   when numbering.
   - `check`: headers are valid; ids are unique; parents and `depends-on` exist; done and dropped tickets have an
     outcome; difference entries follow their README (a shortcut has `revisit-when` or `ticket`; `visible-to: clients`
     has `decided-by: human`).
   - `tree`: the plan as a tree.
   - `ready`: what background agents may take.
   - `next`: the "what's next" list of `tickets/README.md`, in that order. "Since the last human session" means
     everything after the last commit with the trailer `Session: human`.
   - `number`: gives a `proposed-*.md` ticket the next free number when it is triaged.
2. **A project skill `.claude/skills/next/SKILL.md`.** On `/next` or "what's next":
   - run `python3 -I tools/tickets.py next`;
   - ask how much time the human has;
   - present the list in plain words, with a recommendation for each item;
   - at the end, write the decisions into the files and commit them with `Session: human`.
3. **`AGENTS.md`, `README.md` and `tasks/session-brief-port.md`** point to `tickets/README.md` and resolve the
   conflicts:
   - the single orchestrator session against one session per ticket;
   - phase branches and "sessions never commit to phase-N" against the model decided on 2026-12-14: one integration
     branch `main`, ticket branches `t-NNNN-slug`, tags for milestones, and human sessions committing ticket-only
     changes directly on `main`; the merge checklist is rewritten for `main` as well;
   - where reports go: the ticket's outcome.

   Keep `AGENTS.md` short: a rule that a check enforces is not repeated in prose.

Changing the process is decision tier human: the human sees the changes to `AGENTS.md`, `README.md` and the brief
before they are merged.

## Done when
- `python3 -I tools/tickets.py check` passes on the repository.
- `next` lists [T-0008](T-0008-decide-move-over-scope-and-order.md) first on the state of 2026-12-14.
- `/next` works in a fresh session.
- `AGENTS.md`, `README.md` and the brief agree with `tickets/README.md`, and the human has said yes to them.

## Outcome
