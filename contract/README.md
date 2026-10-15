# External contract

Inventory of what external systems may rely on (SPEC section 3). Produced in task P0-2; empty until then.

Planned files:
- `endpoints.yaml`: every REST endpoint with class, path, method, classification (`external` / `internal` / `unknown`),
  the client that uses it (Admin UI, player, capture agent, Tobira, LTI, API clients, node-to-node), and the
  corpus scenarios that cover it.
- `formats.md`: wire formats external clients exchange (mediapackage XML, catalogs, ACL, OAI-PMH) and the published-media
  URL layout.
- `access-matrix.yaml`: URL pattern → roles extracted from `etc/security/mh_default_org.xml` (P0-3); not enforced yet.
- `deviations.md`: accepted differences from the reference, each with a decision and date.
