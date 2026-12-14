# Tickets

How work is cut up, handed out and recorded. Introduced on 2026-12-14 by the consolidation ticket
([T-0005](T-0005-consolidation/README.md)). Until [T-0006](T-0006-ticket-tooling.md) has updated `AGENTS.md`, that file
still describes the older flow with one long orchestrator session; for work done through a ticket, this file applies.

## Why tickets
The first stretch of the project ran as one long chat with an orchestrating agent. Context drifted, decisions got lost in
the conversation, little ran in parallel, and the written state fell behind the code. A ticket fixes the unit of work:
**one ticket, one session, fresh context**, and everything the session needs or learns is in the ticket file, not in a
chat.

## A ticket
One Markdown file in this folder, `T-0042-short-slug.md`. A ticket with attachments (a review packet, walkthrough notes)
is a folder `T-0042-short-slug/` with the ticket itself in `README.md`.

```
---
id: T-0042
title: Record the slice scenarios against the reference
kind: work            # map | work | decision | review | walkthrough
status: ready         # proposed | ready | in-progress | waiting | done | dropped
parent: T-0005
depends-on: [T-0041]  # optional
decides: human        # optional, makes the decision tier stricter (see below)
owner:                # who works on it right now; empty when nobody does
---
## Context
## Done when
## Outcome
```

- **Context:** what and why, with links to files. Written so that a fresh session without any chat history can start
  from it: no "as discussed".
- **Done when:** concrete and checkable. "The tests pass" is fine, "looks good" is not.
- **Outcome:** filled by whoever finishes the ticket: what was done, how it was verified, what was not verified,
  decisions taken (and by whom), new tickets and new entries in [`../differences/`](../differences/README.md). For
  `dropped`: why.

Done and dropped tickets stay in the folder; they are the history.

### Map tickets
A map ticket stands for a piece of the plan and has children: the tickets whose `parent` it is. The whole plan is the
tree under [T-0001](T-0001-opencast-on-quarkus.md).
- A map ticket is broken into children only when the work gets close (the frontier). Until then it is one file with a
  short context.
- The parent never lists its children. They are found by their `parent` field
  (`grep -rl "^parent: T-0005" tickets/`), so no list can go stale.
- A map ticket's "Done when" includes a **retrospective**: a demo of what was built (where there is something to show),
  what we learned, the pass over `differences/` described in its README, and any change to the plan or the ADRs,
  recorded as new tickets.

### Kinds

| kind | who works on it | who closes it |
|---|---|---|
| `map` | broken down together with a human; the children do the work | a human, after the retrospective |
| `work` | an agent, usually in the background in its own worktree | the agent, when "Done when" holds |
| `decision` | a human; an agent prepares it: the question, a concrete example, options, a recommendation, and what happens meanwhile | a human |
| `review` | a human with an agent, from a review packet that an agent prepared (usually a work ticket of its own) | a human |
| `walkthrough` | a human asks, an agent answers from the code with evidence; the questions and answers are kept as an attachment | a human |

### Status
- `proposed`: anyone may create one, as `proposed-short-slug.md` without a number. Nobody works on it before triage.
- `ready`: triaged, numbered, and the context is enough for a fresh session.
- `in-progress`: `owner` is set.
- `waiting`: blocked; `depends-on` or the context says on what.
- `done` or `dropped`: the outcome is filled in.

Numbers are given at triage (the next free number), so parallel sessions never pick the same one.

## Decision tiers
Who may decide a question that comes up while working. The table applies to every ticket; a ticket can make it stricter
with `decides: human`. When in doubt, take the stricter tier.

| tier | meaning | examples |
|---|---|---|
| **agent** | the agent decides and mentions it in the outcome | naming, structure inside a module, fixing a broken build or test setup, creating `proposed` tickets and difference entries |
| **agent+log** | the agent decides and goes on, but marks it **decided by agent** in the outcome or as a difference entry, so a human sees it at the next "what's next" | small dependencies (ADR-0011), internal design choices that are cheap to undo, normaliser rules that only make the reference stable against itself (generated ids, timestamps) |
| **human** | the agent stops that part, writes a `decision` ticket, and continues with other parts or other tickets meanwhile | anything clients can see (paths, formats, status codes, accepting a deviation); database schema and persistence mapping; node-to-node and security design; dropping behaviour; big dependencies or a real trade-off between alternatives; changing or replacing an ADR; changing this process; merging into `main`, pushing, deleting branches, rewriting history, anything that leaves the machine |

**Anything that makes a difference between old and new disappear from the tests is tier human**: a normaliser rule, a
golden file, a changed test expectation. A golden file must say where it came from (`recorded_from`); if the old
system's output cannot be obtained, the test is marked as a regression test only and the gap is recorded as a
difference. It is never presented as parity.

## Sessions
**Starting:** read this file, the ticket, and its parents up to the root. For code work, create a worktree and a branch
`t-0042-short-slug` from `main` (build rules: `AGENTS.md`). Set `status: in-progress` and `owner`.

**Finishing:** fill in the outcome. Create `proposed` tickets for follow-ups, and difference entries for anything that
now differs from Opencast or that you noticed about Opencast. Commit the ticket file together with the work.

**Branches:** `main` is the only integration branch; there are no phase branches (since 2026-12-14). The end of a
milestone is a tag on `main`, for example `ai-rewrite/phase-0-done`.

**Where ticket changes are committed:** code work goes on the ticket's branch and is merged into `main` after a human's
yes. Changes that touch only `tickets/` or `differences/` and are made in a session with a human (a decision, a triage,
a new ticket) are committed directly on `main`: they are records, and the next session has to see them. Mark such
commits with the trailer `Session: human`. (`AGENTS.md` still describes phase branches; T-0006 rewrites that part.)

**Background agents** take `ready` tickets of kind `work` that have no owner and whose `depends-on` tickets are done.
Whoever starts a background agent sets `owner` on the ticket first, so that two agents never take the same one.

## "What's next"
A human can open a fresh session without preparing anything and say "what's next" (or `/next`, once T-0006 has added
it). The agent asks how much time there is and hands over a short list, most important first:
1. Things only a human can do that block other work: decisions with dependent tickets, reviews that a merge waits for,
   branches waiting to be merged.
2. `proposed` tickets, each with a one-line recommendation (make it ready, merge it into another, drop it). This is the
   triage.
3. What happened since the human's last session: finished tickets and their outcomes, new demos, new difference entries.
4. Differences that need a look: triggers that fired, shortcuts without a ticket that removes them, entries decided by an
   agent that no human has seen yet.
5. Bigger items: open reviews and walkthroughs.
6. If nothing else is open: the frontier, a map ticket that has not been broken down yet.

The human can always bring their own topic instead. The list is computed from the ticket headers, `differences/` and the
git history (everything after the last `Session: human` commit), not from anyone's memory; until `tools/tickets.py`
exists (T-0006), the agent reads the headers itself. Whatever is decided is written into the files and committed at the
end of the session.

If nobody triages, the background agents run out of `ready` tickets and stop. That is intended.

## Later: GitHub
The header uses only what GitHub issues have (title, labels for kind and status, parent and linked issues, assignee), so
the tickets can be moved to issues later with a script.
