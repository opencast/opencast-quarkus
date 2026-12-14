# Differences

What we know about the new system compared with Opencast, one file per entry. Tickets are work and get closed; the
entries here are lasting facts. They feed the human docs ("what is different"), the migration notes, and the regular
look at what we might want to change. Introduced on 2026-12-14
([T-0005](../tickets/T-0005-consolidation/README.md)). The existing registers (`decisions/REVISIT.md`,
`contract/deviations.md`, the ledger notes, the corpus's list of reference bugs) are moved here interactively
([T-0007](../tickets/T-0007-move-over-existing-material.md)).

## Three kinds

| kind | meaning | example | lifetime |
|---|---|---|---|
| `conscious` | we changed it on purpose | node-to-node calls below `/internal`; `;charset=UTF-8` on response types | permanent; looked at again only when its trigger happens |
| `shortcut` | a temporary simplification | the series service is a stub; the download distribution runs on the worker | until it is removed; must say what removes it |
| `inherited` | Opencast behaviour we keep, but noticed: a bug, an oddity, an opportunity | the dispatch lease computes its expiry with the JVM clock and compares it with the database clock; `GET /api/events?offset=N` beyond the end answers 500 | until we change it (it then becomes `conscious`) or report it upstream |

Strictly, `inherited` entries are not differences, since old and new behave the same. They are kept here so that there
is one place to look. The folder name and the names of the kinds are provisional: they are decided in the
retrospective of [T-0007](../tickets/T-0007-move-over-existing-material.md), once there are entries to judge them by.

## An entry
`differences/short-slug.md`. There are no numbers: the slug is the id, so parallel sessions do not collide.

```
---
title: The dispatch lease uses the JVM clock for the expiry and the database clock for the comparison
kind: inherited          # conscious | shortcut | inherited
area: serviceregistry    # module or topic
visible-to: none         # clients | operators | none
status: active           # active | gone (no longer differs; the file stays)
decided-by: agent        # human | agent: who accepted it (conscious and shortcut entries)
revisit-when:            # a condition, or a ticket; for a shortcut: what removes it
ticket:                  # the ticket that acts on it, if there is one
reviewed: T-0005         # the last retrospective or walkthrough that looked at it
---
## What
Old and new behaviour, with a concrete example: a request and its answer, a config key, a table.
## Why
## Evidence
Files, tests, scenario steps.
```

Rules:
- `visible-to: clients` is a deviation from the external contract: `decided-by` must be `human` (decision tiers in
  [`../tickets/README.md`](../tickets/README.md)).
- `visible-to: operators` (config keys, paths, database, files) is what the migration notes are built from. Name old and
  new precisely: key names, units, defaults.
- A `shortcut` needs a `revisit-when` or a `ticket` that says what removes it.
- Entries with `decided-by: agent` are shown to a human at every "what's next" until `reviewed` names a session in which
  a human looked at them.
- Agents add entries while they work and do not fix inherited things in passing; that keeps the port diffs readable. A
  fix is a ticket of its own, with its own visible diff.

## When entries are looked at
- At every "what's next": new entries since the human's last session, and entries decided by an agent.
- At every map ticket's retrospective: shortcuts without a ticket that removes them, triggers that fired, `revisit-when`
  naming the ticket being closed, entries that nobody has looked at for a long time (`reviewed`). Whatever we want to act
  on becomes a ticket.
