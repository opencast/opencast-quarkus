## Cross-cutting questions found while building the inventory

1. **RESOLVED 2026-10-15 (human decision): node-to-node traffic moves to `/internal/<original path>`; `endpoints.yaml` keeps the external path and records `internal_path` for entries with `node_to_node: yes`.** Original question: **Mixed internal/external paths (ADR-0006 fallback).** `node_to_node: yes` in `endpoints.yaml` marks paths that are
   both client-facing and called by a `*-remote` proxy or the dispatcher: `/series`, `/recordings` (scheduler),
   `/workflow`, `/editor`, `/lti-service`, `/statistics`, `/oaipmhinfo`, plus every job-producer path
   (`/{service}/dispatch` and friends). Per ADR-0006 the fallback is a dedicated `/internal` prefix for node-to-node calls
   if the same path is used by both. Decision needed for P0-10: keep one port with per-path mTLS rules (impossible
   where the path is shared) or move node-to-node calls (remote proxies, dispatcher) to `/internal/...`.
2. **Admin UI and Editor source were not available** (submodules empty). Admin-UI usage is inferred from the
   `ROLE_UI_*` rules in `mh_default_org.xml` and the `/admin-ng/*` namespace. Calls to non-`/admin-ng` paths by the Admin UI
   (e.g. `/acl-manager`, `/workflow`, `/staticfiles`, `/services`, `/assets/assets`, `/info`, `/files`) are therefore
   inferred. Verify by recording the UI against the reference (P0-1 / harness corpus).
3. **ROLE_ADMIN catch-all** (`/**` -> ROLE_ADMIN): any endpoint without an explicit rule is reachable by an admin
   user, so the access matrix does not prove it is used.
4. **Static UI submodules** (`admin`, `editor`, `studio`, `static`, `engage-ui`, `engage-paella-player-8`, `lti`,
   `graphql-ui`, `runtime-info-ui`): serving model (embedded vs. separate artifact) is a packaging decision; the
   URL paths in `extra-endpoints.csv` are what must stay stable.
5. **Authentication protocols are part of the external contract**: form login at `/j_spring_security_check`, HTTP Basic
   and Digest (used by capture agents, API clients and, today, node-to-node), LTI 1.1 OAuth, CAS/Shibboleth/JWT
   (deferred, ADR-0008). Digest for node-to-node goes away with mTLS (ADR-0006); but capture agents may still use
   Digest, so confirm with pyCA/other agents whether Basic-only is acceptable.
6. **`/metrics` (Prometheus format)** and `/docs.html`/`/rest-docs` are scraped / used by operators; ledger proposes
   to drop their modules. Confirm that Micrometer's metric names are acceptable.
7. **External API version negotiation** via `Accept: application/vX.Y.Z+json` (1.0.0 .. 1.12.0); confirm all versions
   must be kept.
8. **OAI-PMH server** is registered dynamically (not a JAX-RS class) at a configurable mount point; the metadata
   formats (`oai_dc`, `matterhorn`, `matterhorn-inlined`) are part of the contract (see formats.md).
9. **Published-media directory layout** (`downloads/<org>/<channel>/<mp>/<element>/<file>`) is read directly by external
   web servers in common setups, although SPEC section 3 lists the filesystem layout as free to change. Decide whether it
   is part of the contract.
10. **Items marked "(to verify)" in formats.md** (iCalendar attachment layout, ACL custom actions, Wowza/S3 URL schemes,
    mediapackage parsing tolerance) need corpus-based checks against the reference (P0-1/P0-5).
11. **Endpoints classified from the access matrix and docs only.** No client traffic was observed; the harness corpus
    (browser recordings of Admin UI, player, Studio, a capture agent, Tobira) should confirm or correct every row of
    `classification.csv`, especially the `external` ones whose client is inferred.

## UI-source check (2026-10-15)
Real client calls were grepped in `reference/work/ui-src/{admin,editor,studio}`. Findings:
- Admin UI uses `/admin-ng/*` plus `/info/me.json`, `/services/{health.json,maintenance,sanitize}`,
  `/acl-manager/acl/{id}` (GET), `/staticfiles/` (POST), `/sysinfo/bundles/version`, `/api/info/organization/properties/engageuiurl`,
  `/ui/config/admin-ui/*`, `/play/{id}` (link only). It does **not** call `/workflow`, `/series`, `/files`, `/assets`,
  `/recordings`, `/capture-admin`, `/userdirectory` paths.
- These 12 `/admin-ng` endpoints are not called by the pinned Admin UI (kept `external` because of the namespace and the
  `ROLE_UI_*` rules; a human may downgrade): GET `/admin-ng/event/catalogAdapters`, POST `/admin-ng/event/workflowProperties`,
  GET `/admin-ng/tasks/processing.json`, GET `/admin-ng/oc-version/version.json`, PUT/DELETE
  `/admin-ng/user-settings/setting/{settingId}`, GET `/admin-ng/series/{id}/properties`, POST/DELETE
  `/admin-ng/series/{id}/property[/{name}]`, GET `/admin-ng/series/{id}/property/{name}.json`,
  GET `/admin-ng/resources/providers.json`, GET `/admin-ng/resources/{source}.json` (the UI uses fixed names like
  `SERIES.json`, so the generic path may still be hit).
- Editor calls only `/editor/{id}/{edit.json,metadata.json,lock}` (+ `lock/{uuid}` DELETE).
- Studio calls `info/me.json`, `lti`, `studio-api/series.json` and `ingest/{createMediaPackage,addDCCatalog,addAttachment,addCatalog,addTrack,ingest}`
  (with HTTP Basic when it has credentials).
- Still open: `/files/**` (working-file-repository) and `/users` `/roles` `/groups` `/user-utils` (userdirectory): see unknowns.md.
