# Module ledger

`modules.csv` has one row per Opencast module (229). It is the shared plan and progress record for humans and agents.

**Generated columns** (refreshed by `python3 -I tools/make-ledger.py` from the repository root; it reads `old-opencast/`):
`module`, `kind` (api / impl / remote / workflowoperation / ffmpeg / other), `layer` (dependency depth; layer 0 has no
internal dependencies), `loc`, `main_files`, `test_files`, `ds_files` (files using OSGi DS), `osgi_api_files`
(`BundleContext` / `ServiceTracker` / …), `config_files` (ConfigAdmin / `@Designate`), `javax_files`, `rest_resources`, `rest_contract` (endpoint counts per classification from `contract/endpoints.yaml`),
`jpa_entities`, `internal_deps`.

**Phase columns** (`phase`, `slice_layer`, `order`, `dist`) are generated too, from the hand-edited `phases.csv` in this
folder (module,phase,slice_layer,order,dist); meaning of the values and the Phase 1 decisions D1-D8 are in [phase1.md](phase1.md).

**Edited columns** (kept when the file is regenerated):
- `action`: `copy` (jakarta rename only), `adapt` (keep logic, replace wiring), `rewrite`, `defer` (auth / identity
  layer, later), `drop` (replaced by Quarkus), `ui-assets` (packaging, not a code port). A trailing `?` means the value
  is a **seeded proposal that no human has reviewed yet**; remove the `?` when reviewed.
- `status`: `todo` → `in-progress` → `done-unreviewed` → `done`, or `blocked`. (`in-review` is used while the guided review of SPEC section 7 is under way; review is deferred until something runs, decided 2026-10-21.)
  `python3 -I tools/check-ledger.py` compares the rows with the modules of the reactor (`--write` fixes ported rows); the
  orchestrator runs it at every merge (AGENTS.md, "Merging a session").
- `owner`: the agent / person working on it, to avoid duplicate work.
- `notes`: decisions, deviations from the reference, OSGi dynamics found, links to proposals.

**Seeding heuristics (rough):** `copy` = no OSGi usage in any file; `adapt` = everything else; the `drop`, `defer` and
`ui-assets` lists are named explicitly in `tools/make-ledger.py`. Note that `adapt` is a broad bucket: most modules in it
only use `@Component` and `@Reference` as thin wiring around logic that is kept.

Current seed: 150 adapt, 53 copy, 13 defer, 7 ui-assets, 6 drop (all proposed).
