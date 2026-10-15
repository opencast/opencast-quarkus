# Reference build

The frozen old system used as the oracle for differential testing (ADR-0009). To be built in task P0-1.

- **Source:** `opencast/` at commit `6c17574425cfefbcdaccfac8f49b5bdc0b8da52c` (2026-10-14, 22-SNAPSHOT). If the
  reference is ever updated, record the new commit here and re-record all golden files.
- **Submodules:** `modules/admin`, `modules/editor`, `modules/studio` are git submodules and are empty in the current
  checkout. Initialise them and record their pinned commits here (needed for the Admin UI flows).
- **How to build and run it today:** the recipe in `opencast/CLAUDE.md` (build with `-Pdev`, start OpenSearch via the
  compose files in `opencast/docs/scripts/devel-dependency-containers/`, start the distribution, log in with the
  development admin account, smoke test with the `addMediaPackage/fast` ingest endpoint).
- **To produce here:** scripts / compose files that do the above reproducibly; a variant with the JaCoCo agent; start,
  stop, reset-to-clean-state and health-check commands; the pinned list of container images and versions.
- **Rules:** the reference is read-only; do not patch it. If it must change to be testable (for example a fixed clock),
  the patch is a documented, minimal overlay and is itself reviewed.
