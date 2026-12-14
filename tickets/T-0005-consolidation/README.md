---
id: T-0005
title: Consolidation of everything built so far
kind: map
status: in-progress
parent: T-0001
owner:
---
## Context
A review of the approach on 2026-12-14 ([`review-2026-12-14.md`](review-2026-12-14.md), with the discussion that
followed) found that the port itself is faithful, but that the evidence and the visibility are not where the documents
claim:
- `done-unreviewed` only means "in the build";
- the recorded scenarios cannot run against the new system yet;
- some tests encode the new output instead of the old;
- decisions that should involve a human happened in a chat or not at all;
- there are no docs for humans.

Working in one long chat session was one of the causes.

This ticket introduces the ticket workflow ([`../README.md`](../README.md)) and the difference log
([`../../differences/README.md`](../../differences/README.md)). It uses them to consolidate everything built so far:
the Phase 0 foundations (reference build, contract inventory, harness and corpus, ADRs, process documents) and Phase 1
Layers 1-4. That is why it sits directly under the root and not under Phase 1. Layer 5
([T-0009](../T-0009-layer-5-and-slice-runs.md)) waits for it. It is the first map ticket of the new process. The format
and the decision tiers were written in the review session itself.

Candidate topics from the review. They are not tickets yet; they become tickets through
[T-0007](../T-0007-move-over-existing-material.md) and "what's next":
- **Tooling:** ticket tooling and `/next` ([T-0006](../T-0006-ticket-tooling.md)).
- **Moving over:** the existing registers and proposals, interactively ([T-0007](../T-0007-move-over-existing-material.md)).
- **Review machinery:**
  - a surface diff of old against new (endpoints, config keys, tables, public API);
  - improvements to `tools/port-report.py` (pairing for split files, non-Java files, flags);
  - a check that every golden file comes from the reference;
  - a format for review packets.
- **Pilot review of the foundation:** service registry and dispatcher, node client and node security, the JSON/XML
  writers of `rest-support`, with a walkthrough.
- **An oracle for the slice:**
  - the slice workflow on the reference (an extra workflow file there is fine, decided on 2026-12-14);
  - scenarios that use only slice endpoints;
  - a minimal L3 (final mediapackage XML, ffmpeg command lines).
- **Fixes:**
  - composer golden files recorded from the old jars;
  - the JSON writer question (a decision with examples);
  - the test that asserts the new JSON shape;
  - a test for inserting workflow operations in the middle of a running workflow;
  - status computed from evidence instead of reactor membership;
  - migration notes seeded from what exists.
- **Open design questions:**
  - node identity and passing the user between nodes (leaning towards JWT);
  - a review of each ADR with a human;
  - the cost of a Quarkus worker that joins an old Opencast cluster.
- **Visibility:** a human doc "how the new Opencast works", a scripted two-node demo.

## Done when
- The ticket workflow is in use: `tools/tickets.py` and "what's next" work, and `AGENTS.md` agrees with
  `tickets/README.md`.
- The existing material is moved over (T-0007).
- What exists has the evidence that the children decide on. At least the foundation of Layers 1-4 is reviewed with the
  new method, and the ADRs are confirmed or replaced.
- Layer 5 ([T-0009](../T-0009-layer-5-and-slice-runs.md)) is broken into tickets that carry the new checks.
- Retrospective: a demo, what we learned, the pass over `differences/`, and changes to the plan.

## Outcome
