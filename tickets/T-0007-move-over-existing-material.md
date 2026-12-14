---
id: T-0007
title: Review and move over the existing material
kind: map
status: in-progress
parent: T-0005
owner:
---
## Context
Before tickets and `differences/` existed, knowledge was kept in several registers, proposals, notes and READMEs.
Moving it over is done interactively, item by item, with a human. It is the first full review of where things stand,
and the first gain in visibility.

How the walkthrough of one source works:
1. The agent presents one item at a time: what it is in plain words, its real current state (checked against the code,
   not only against the document), and a suggestion.
2. The human decides: a difference entry (and which kind), a ticket, dropped, or later.
3. When a source is done, its old file is closed with a pointer to where the content went. It is not deleted.

Which sources, in which order, and in how many sessions is decided first, in
[T-0008](T-0008-decide-move-over-scope-and-order.md).

## Done when
- Every source chosen in T-0008 has been walked through. Each item ended as a difference entry, a ticket, or a recorded
  "dropped".
- The old files say where their content went.
- A short retrospective: what this showed about the state of the project.
- The name of `differences/` and its three kinds are confirmed or changed, now that there are entries to judge them by.
  The name was left open on 2026-12-14; none of the alternatives (`parity/`, `vs-opencast/`, `findings/`) convinced.

## Outcome
