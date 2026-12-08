# tools/

Python 3, standard library only. Run from the repository root. Tools that read the old Opencast use `old-opencast/` (`tools/fetch-opencast.sh`).

| tool | purpose |
|---|---|
| `make-ledger.py` | (re)generate `ledger/modules.csv` from the Opencast tree |
| `make-endpoints.py`, `make-access-matrix.py`, `jacoco-contract-report.py` | contract / access-matrix / coverage reports |
| `port-report.py` | port-diff report: what a human must look at in the ported code (below) |

## port-report.py

```
python3 -I tools/port-report.py                       # all subprojects in skeleton/modules
python3 -I tools/port-report.py --modules common,persistence --max-hunk-lines 120
```

Writes (generated, marked as such, not meant for commit): `tools/out/port-report.md` (summary, sorted by residue),
`tools/out/modules/<module>.md` (details), `tools/out/port-report.json` (per file numbers, for later tooling).
It only reads `opencast/` and `skeleton/`; it needs no Maven.

How it works
1. **Pairing** each `.java` file of a new subproject with its original: explicit rows in `tools/port-map.csv`
   (`file`), else the same package path in the old modules listed for the subproject (`module` row; default: the
   old module with the same name), else the same package path in any old module (`via fqn`). Files without a
   partner are "added"; old files nobody claims are "unported" (listed per subproject, whole old module).
   `new` rows mark subprojects that have no original at all. Map `subst` ("a=>b;c=>d") renames packages in the old text.
2. **Prediction**: the rules in `tools/port-rules.json` are applied to the OLD file: `javax.* -> jakarta.*`
   (imports, FQNs, Javadoc), `@Component/@Reference/@Activate/@Deactivate` -> CDI annotations (ADR-0003, with the
   needed imports), OSGi DS imports dropped, per-subproject package renames. Line regex rules (`line_rules`) are
   available for further code rewrites.
3. **Normalisation** before diffing: comments are split off, imports are compared as sets (removed imports whose type
   is no longer used count as checkstyle cleanup), whitespace, wrapping, import order and the licence header are ignored.
4. **Residue** = code lines (and imports) of the prediction that do not match the new file; comments are judged by word
   diff separately (`comments-only` files are cheap to skim).
5. Per subproject: files unchanged / mechanical / comments-only / residue / added, line counts, unported old files,
   dropped methods (name based), OSGi API uses in the originals with what replaced them (`replaced`/`removed`/`KEPT`),
   tests (dropped/added test methods, newly `@Disabled`), links to ledger notes, proposals and ADRs mentioning the module.

Extending: add a `rename_prefix` / `annotations` entry or a `line_rules` regex to `port-rules.json`, re-run, and check
that the residue shrinks without hiding real changes (the diff section shows exactly what is left). Ideas for
Phase 2: each rule is a candidate OpenRewrite recipe; the report then shows what the recipes did not cover.

Known limits: rules also rewrite string literals; method/test detection is regex based; only `.java` files are
compared (no resources, poms, config); moved code is residue; an interface turned into a record is one big hunk;
residue counts lines, not effort.
