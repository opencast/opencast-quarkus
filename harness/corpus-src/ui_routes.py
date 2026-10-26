"""Area admin-ng / ui: scenarios generated from the browser recordings in ui-recordings/ (tools/ui-record.mjs drives headless Chrome against the reference and stores the
XHR/fetch calls of each route and click). Every distinct GET/POST data call of a recording becomes a step; ids of the entities the UI happened to show are replaced by the
entities the scenario creates itself. Re-record with tools/ui-record-all.sh."""
import json
import os
import re
from urllib.parse import unquote

from lib import S, obs, JSON, part, jpart, API_ACL, file_part, wait_event, regex_id, UUID_RX

HERE = os.path.dirname(os.path.abspath(__file__))
REC = os.path.join(HERE, "ui-recordings")
SKIP = ("/services/health.json",)          # polled by the UI every few seconds; state dependent and flaky under load (see README)
STATIC = ("/admin-ui/", "/paella8/ui/", "/engage/ui/", "/editor-ui/", "/studio/", "/ltitools/", "/favicon", "/icons/")
BODY_NONE = ("/admin-ng/job/jobs.json", "/admin-ng/services/services.json", "/admin-ng/server/servers.json",     # change with every job that ran
             "/admin-ng/resources/ACL.json", "/admin-ng/resources/ACL.DEFAULTS.json",                                    # keys are database ids of the default managed ACLs
             "/admin-ng/resources/SERIES.WRITE_ONLY.json", "/admin-ng/resources/events/filters.json",                    # list every series / agent that exists
             "/admin-ng/resources/series/filters.json", "/admin-ng/resources/recordings/filters.json",
             "/admin-ng/resources/jobs/filters.json", "/admin-ng/resources/users/filters.json", "/admin-ng/resources/groups/filters.json",
             "/admin-ng/resources/acls/filters.json", "/admin-ng/resources/themes/filters.json", "/admin-ng/resources/playlists/filters.json",
             "/admin-ng/resources/services/filters.json", "/admin-ng/resources/servers/filters.json", "/admin-ng/series/new/themes",
             # global tables: what they list depends on every other scenario (the dedicated scenarios compare filtered lists)
             "/admin-ng/event/events.json", "/admin-ng/series/series.json", "/admin-ng/playlists", "/admin-ng/capture-agents/agents.json", "/admin-ng/themes/themes.json",
             "/admin-ng/acl/acls.json", "/admin-ng/groups/groups.json", "/admin-ng/users/users.json", "/admin-ng/resources/STATS.json")


def load(name):
    with open(os.path.join(REC, name), encoding="utf-8") as f:
        return json.load(f)


def calls(name):
    """Distinct data calls in recorded order: (method, url, post)."""
    seen, out = set(), []
    for step in load(name):
        for c in step["calls"]:
            if c["type"] not in ("XHR", "Fetch") or c["url"].startswith(STATIC) or c["url"].split("?")[0] in SKIP:
                continue
            key = (c["method"], c["url"], c.get("post"))
            if key in seen:
                continue
            seen.add(key)
            out.append(key)
    return out


def add_calls(s, name, subst, prefix, extra_capture=None):
    n = 0
    for method, url, post in calls(name):
        for a, b in subst:
            url = re.sub(a, b, url)
        n += 1
        path, _, q = url.partition("?")
        query = {}
        if q:
            for kv in q.split("&"):
                k, _, v = kv.partition("=")
                query[unquote(k)] = unquote(v)
        sid = "%s-%02d" % (prefix, n)
        body = {"headers": ["Content-Type"], "body": "none" if path in BODY_NONE else "auto"}
        if method == "GET":
            st = s.step(sid, "GET", path, query=query or None, headers={"Accept": "application/json, text/plain, */*"}, expect=[200, 404, 503], observe=body,
                        desc="Recorded UI call: GET " + url)
        else:
            form = {unquote(k): unquote(v) for k, _, v in (kv.partition("=") for kv in (post or "").split("&") if kv)} if post else {}
            st = s.step(sid, method, path, query=query or None, form=form or None, expect=[200, 204, 400], observe=body, desc="Recorded UI call: %s %s" % (method, url))
        if extra_capture and extra_capture[0](path):
            st["capture"] = extra_capture[1]
    return n


def build():
    events()
    routes()


def events():
    s = S("admin-ng", "ui-admin-event-details", "Admin UI event table and event details modal (metadata, assets, publications, workflows, access policy, comments) as recorded with headless Chrome on the reference, "
          "replayed sequentially against an event the scenario creates (newest event, so it is the first table row).", ["admin-ui", "browser-recorded"])
    s.rule("operation-ids", "json-epoch", "Numeric operation / workflow ids (database sequence).", paths=["[*].id", "results[*].id"]) if False else None
    s.rule("current-acl-id", "json-drop", "Numeric id of the managed ACL matching the event ACL.", paths=["**.current_acl"])
    s.rule("ui-event-list-ids", "json-epoch", "Numeric workflow ids in event detail lists.", paths=["results[*].id", "[*].id"])
    s.var("tag", "ocharness-ui-events")
    s.fixture("clip", duration=2, size="160x120", rate=10, audio=False)
    payload = {"metadata": [{"flavor": "dublincore/episode", "title": "EVENTS.EVENTS.DETAILS.CATALOG.EPISODE", "fields": [{"id": "title", "value": "UI event ${tag}", "type": "text"}]}],
               "processing": {"workflow": "publish-uploaded-assets", "configuration": {}},
               "access": {"acl": {"ace": [{"action": "read", "allow": True, "role": "ROLE_ADMIN"}, {"action": "write", "allow": True, "role": "ROLE_ADMIN"}]}},
               "source": {"type": "UPLOAD"}, "assets": {"workflow": "publish-uploaded-assets", "options": [{"id": "track_presenter", "type": "track", "flavorType": "presenter", "flavorSubType": "source", "multiple": False, "displayOrder": 1, "accept": ".mp4"}]}}
    s.step("create", "POST", "/admin-ng/event/new", multipart=[part("metadata", json.dumps(payload)), file_part("track_presenter.0", fixture="clip", filename="c.mp4", content_type="video/mp4")],
           expect=201, observe={"body": "none"}, capture={"event_id": regex_id(UUID_RX)})
    wait_event(s, "wait-processed", "${event_id}")
    rec_event = re.search(r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", " ".join(c[1] for c in calls("admin-events.json"))).group(0)
    add_calls(s, "admin-events.json", [(re.escape(rec_event), "${event_id}"), (r"/workflows/\d+", "/workflows/${workflow_id}")], "events",
              extra_capture=(lambda p: p.endswith("/workflows.json"), {"workflow_id": {"json": "results[0].id", "kind": "id"}}))
    add_calls(s, "admin-event-wizard.json", [], "wizard")
    s.step("delete", "DELETE", "/admin-ng/event/${event_id}", expect=[200, 204], observe={"body": "none"})


def routes():
    s = S("admin-ng", "ui-admin-routes", "Every Admin UI page load (events, series, playlists, recordings, jobs, servers, services, users, groups, ACLs, themes, statistics, imprint/privacy) "
          "and the first-row details calls, as recorded with headless Chrome on the reference. Entities the UI showed in the first row are created here first.", ["admin-ui", "browser-recorded", "read-only"])
    s.rule("numeric-ids", "json-epoch", "Database ids of ACLs / themes (sequence values).", paths=["id", "results[*].id", "**.id"]) if False else None
    s.var("tag", "ocharness-ui-routes")
    s.step("series", "POST", "/api/series", headers=JSON, expect=201, capture={"series_id": {"json": "identifier", "kind": "id"}},
           multipart=[jpart("metadata", [{"flavor": "dublincore/series", "fields": [{"id": "title", "value": "UI series ${tag}"}]}]), jpart("acl", API_ACL)])
    s.step("acl", "POST", "/admin-ng/acl", form={"name": "ui-acl-${tag}", "acl": json.dumps({"acl": {"ace": [{"action": "read", "allow": True, "role": "ROLE_ADMIN"}]}})}, expect=[200, 201], observe=obs(), capture={"acl_id": {"json": "id", "kind": "id"}})
    s.step("theme", "POST", "/admin-ng/themes", form={"name": "ui-theme-${tag}", "description": "x", "bumperActive": "false", "trailerActive": "false", "titleSlideActive": "false", "licenseSlideActive": "false", "watermarkActive": "false"},
           expect=200, observe=obs(), capture={"theme_id": {"json": "id", "kind": "id"}})
    add_calls(s, "admin-routes.json", [(r"/acl/\d+", "/acl/${acl_id}"), (r"/themes/\d+", "/themes/${theme_id}")], "route")
    for name, pre in [("admin-series.json", "series"), ("admin-series-wizard.json", "series-wizard"), ("admin-users.json", "users"), ("admin-groups.json", "groups"),
                      ("admin-acls.json", "acls"), ("admin-themes.json", "themes"), ("admin-playlists.json", "playlists"), ("admin-system.json", "system")]:
        add_calls(s, name, [(r"/acl/\d+", "/acl/${acl_id}"), (r"/themes/(\d+)(\.json|/usage\.json)", r"/themes/${theme_id}\2")], pre)
    s.step("series-delete", "DELETE", "/api/series/${series_id}", headers=JSON, expect=[200, 204], observe={"body": "none"})
    s.step("acl-delete", "DELETE", "/admin-ng/acl/${acl_id}", expect=[200, 204], observe={"body": "none"})
    s.step("theme-delete", "DELETE", "/admin-ng/themes/${theme_id}", expect=[200, 204], observe={"body": "none"})
