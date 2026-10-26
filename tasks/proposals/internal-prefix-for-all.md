# Proposal: serve every `internal` endpoint under `/internal`, not only the node-to-node ones

Status: **proposal** from P0-10; touches `tools/make-endpoints.py` (P0-2) and ADR-0006.

## Problem
`endpoints.yaml` gives an `/internal/...` alias only to endpoints with `node_to_node: yes`. Of the 250 endpoints
classified `internal`, 76 have none (`/assets/*`, `/acl-manager/*`, `/smil`, `/index`, `/incidents`, `/users`, `/groups`,
`/roles`, `/org`, `/user-utils`, `/termination`, `/sysinfo/bundles/*`, ...). They stay on their own paths, so the mTLS
rules need per-prefix entries and carve-outs (`/assets/assets/*`, `GET /acl-manager/acl/{aclId}`, ...). The spike made this
work, but it is the fragile part: Quarkus path patterns cannot exclude siblings of a `{variable}` segment and a rule with
`methods` needs a complement. Every new shared prefix needs hand-written rules.

## Options
1. Keep as is: `/internal/**` plus hand-maintained rules for the 76 (what the spike does).
2. Give every `internal` endpoint the alias, i.e. the generator sets `internal_path` whenever `classification` is
   `internal` (and keeps it for external endpoints that nodes call). The rule block shrinks to the single `/internal/**`.

## Recommendation
Option 2. Operator/tooling endpoints (index rebuild, asset moves, incidents) are not part of any external contract (the
classification says so), so moving them costs nothing for clients, and the guard test then reduces to "everything
internal lives below `/internal` and that prefix needs a certificate". Impact: URLs of admin/ops scripts that call these
endpoints directly change (migration notes); the Admin UI uses `/admin-ng/*`, unaffected; `classification.csv` human
review of "internal (was ...)" rows should confirm no UI calls them (several are marked "needs human review").
