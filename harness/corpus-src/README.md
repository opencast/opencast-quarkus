# corpus-src

Python sources that generate `../corpus/<area>/*.json` (task P0-6). The JSON is what the harness runs; this directory only saves typing and keeps shared
payload shapes in one place. Python 3.9, standard library only.

```bash
python3 -I corpus-src/build.py                 # regenerate everything (or: build.py series ingest ...  for single modules)
python3 corpus-src/sum.py <scenario> ...       # run scenarios against $OC_URL and print one line per observed step (development aid)
corpus-src/try.sh <module> [scenario ...]      # rebuild a module and run its scenarios, printing errors only
DEV_EVENT=<id> python3 -I corpus-src/build.py publish   # development: skip the 5-minute creation of workflow-publish-engage-oaipmh and use an existing published event (never record this variant!)
```

| File | Scenarios |
|---|---|
| `lib.py` | builder (`S`), shared payload snippets (ACL, Dublin Core, ids) |
| `static.py`, `info.py`, `search.py`, `misc.py`, `misc2.py` | static pages, system / registry / workflow definitions, OAI-PMH / search / UI config, small services, playlists |
| `admin_ng.py`, `events_admin.py`, `ui_routes.py` | Admin UI backend: lists, users, groups, ACLs, themes, event lifecycle, browser-recorded pages |
| `series.py`, `api_events.py` | series and External API events / workflows |
| `ingest.py`, `scheduler.py`, `scheduler_legacy.py` | ingest service, capture agents, schedulers, calendars |
| `publish.py`, `workflow.py` | full publication run, utility workflows, failure path |
| `ui-recordings/` | browser recordings (`../tools/ui-record.mjs`, `../tools/ui-record-all.sh`) |

Rules of thumb: unique names; generated ids (`s.uuid`, `hex8` vars with `id: true`) for everything the scenario creates; capture server-generated ids with `kind: id`; delete what you create; observe filtered lists, not global ones;
poll for asynchronous states; widen `expect` only where the reference really answers differently by state (the real status is compared anyway).
