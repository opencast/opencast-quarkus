# ADR-0010: Compatibility scope and migration

Status: **Accepted**

## Decision
- Compatibility is required only for the **external contract** (spec section 3).
- Free to change, provided adopters get an easy migration: internal wire formats, configuration, database schema,
  filesystem layout, and (with a migration) workflow definitions and encoding profiles.
- Behaviour should change as little as possible even where internals change.
- Old and new systems are not run side by side in production for any length of time.

## Migration tooling (Phase 4)
| Area | Tool | Verified by |
|---|---|---|
| Database | old schema → new schema | migrate a real installation, run the corpus |
| Files | workspace / asset store / working file repository layout, if changed | same |
| Configuration | old `etc/*.cfg` → Quarkus config | review plus startup check |
| Content | workflows / profiles / templates, only if their formats change | parse and run through the corpus |

## Rules
- Any change to something in the external contract needs a human decision and a ledger entry.
- Every intentional internal change that affects an operator is listed in a "migration notes" file, written while the
  change is made, not afterwards.
