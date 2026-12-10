"""Area api-events: the External API for events, workflows, security, agents, statistics. Shapes follow docs/guides/developer/docs/architecture/api/*.md."""
import json
from lib import S, obs, JSON, part, jpart, regex_id, UUID_RX, API_ACL, file_part, wait_event, MEDIA

SETS = ["publication_status", "contributor", "presenter", "subjects"]


def wf_rules(s):
    s.rule("workflow-operation-ids", "json-epoch", "Numeric operation instance ids of a workflow (database sequence).", paths=["operations[*].identifier"])


def ev_rules(s):
    s.rule("start-time-of-day", "regex", "The 'startTime' metadata field of an event without scheduling is the creation time of day (HH:mm).", pattern="^\\d{2}:\\d{2}$", replace="<time-of-day>", fields=["value"])
    s.rule("sort-event-sets", "json-sort", "External API returns these event fields as sets; their order is not part of the contract.", paths=SETS + ["**.publication_status", "**.subjects"])
    s.rule("sort-acl", "json-sort", "ACL entries are a set.", paths=["acl"], by="role")


def build():
    events_crud()
    events_media_update()
    workflows_api()
    misc_api()


def events_crud():
    s = S("api-events", "apievents-upload-crud", "External API events: create with a presenter track and the publish-uploaded-assets workflow, read with every with* option, list with filters/sort/paging, "
          "metadata (read, update by type and as a whole, delete type), ACL (read, replace, add, remove), media, publications, delete.", ["external-api", "crud", "upload", "workflow"])
    ev_rules(s)
    s.rule("start-date-default", "regex", "The 'startDate' metadata field of an event without scheduling is the creation date (yyyy-MM-dd); like the time of day it "
           "changes every day.", pattern="^\\d{4}-\\d{2}-\\d{2}$", replace="<date>", fields=["value"])
    from publish import encode_rules
    encode_rules(s)
    s.var("tag", "ocharness-api-event")
    s.fixture("clip", duration=4, size="320x240", rate=25, audio=True)
    s.step("series", "POST", "/api/series", headers=JSON, expect=201, capture={"series_id": {"json": "identifier", "kind": "id"}},
           multipart=[jpart("metadata", [{"flavor": "dublincore/series", "fields": [{"id": "title", "value": "Series for ${tag}"}]}]), jpart("acl", API_ACL)])
    s.step("create", "POST", "/api/events", headers=JSON, expect=201, observe=obs(("Content-Type", "Location")), capture={"event_id": {"json": "identifier", "kind": "id"}},
           multipart=[jpart("metadata", [{"flavor": "dublincore/episode", "fields": [
               {"id": "title", "value": "API event ${tag}"}, {"id": "description", "value": "created by the harness"}, {"id": "isPartOf", "value": "${series_id}"},
               {"id": "creator", "value": ["Presenter One", "Presenter Two"]}, {"id": "subject", "value": "harness"}, {"id": "language", "value": "eng"},
               {"id": "license", "value": "CC-BY"}, {"id": "rightsHolder", "value": "Harness"}, {"id": "contributor", "value": ["Someone"]}]}]),
               jpart("acl", API_ACL + [{"allow": True, "role": "ROLE_API_EVENT_READER", "action": "read"}]),
               jpart("processing", {"workflow": "publish-uploaded-assets", "configuration": {}}),
               file_part("presenter", fixture="clip", filename="presenter.mp4", content_type="video/mp4")])
    wait_event(s, "wait-processed", "${event_id}")
    e = "/api/events/${event_id}"
    s.get("get", e)
    s.get("get-all-with", e, query={"withacl": "true", "withmetadata": "true", "withscheduling": "true", "withpublications": "true"})
    s.get("get-sign", e, query={"sign": "true", "withpublications": "true"})
    s.get("get-unknown", "/api/events/does-not-exist", expect=404, observe=obs(()))
    s.get("list-text", "/api/events", query={"filter": "textFilter:${tag}"})
    s.get("list-multi-filter", "/api/events", query={"filter": "textFilter:${tag},status:EVENTS.EVENTS.STATUS.PROCESSED,is_part_of:${series_id}", "sort": "title:ASC", "limit": "5", "offset": "0"})
    s.get("list-filters-misc", "/api/events", query={"filter": "title:API event ${tag},contributors:Someone"})
    s.get("list-with-all", "/api/events", query={"filter": "textFilter:${tag}", "withacl": "true", "withmetadata": "true", "withpublications": "true", "withscheduling": "true"})
    s.get("list-sort-desc", "/api/events", query={"filter": "textFilter:${tag}", "sort": "start_date:DESC,title:ASC"})
    s.get("list-paging-beyond-end", "/api/events", query={"filter": "textFilter:${tag}", "offset": "1"}, expect=[200, 500], observe=obs(()),
          desc="Reference defect recorded as is: an offset at or beyond the result size answers 500 instead of an empty list.")
    s.get("list-write-access", "/api/events", query={"filter": "textFilter:${tag}", "onlyWithWriteAccess": "true"})
    s.get("list-bad-filter", "/api/events", query={"filter": "unknownfilter:1"}, expect=[200, 400], observe=obs(()))
    s.get("list-bad-sort", "/api/events", query={"sort": "unknownfield:ASC"}, expect=[200, 400], observe=obs(()))
    s.get("metadata", e + "/metadata")
    s.get("metadata-type", e + "/metadata", query={"type": "dublincore/episode"})
    s.step("metadata-update-type", "PUT", e + "/metadata", headers=JSON, query={"type": "dublincore/episode"}, expect=[200, 204], observe=obs(),
           multipart=[jpart("metadata", [{"id": "title", "value": "API event ${tag} updated"}, {"id": "description", "value": "changed"}])])
    s.step("metadata-update-bad", "PUT", e + "/metadata", headers=JSON, query={"type": "dublincore/episode"}, expect=[200, 400, 404], observe=obs(),
           multipart=[jpart("metadata", [{"id": "nonexistent-field", "value": "x"}])])
    s.get("metadata-after", e + "/metadata", query={"type": "dublincore/episode"})
    s.step("post-update", "POST", e, headers=JSON, expect=[200, 204], observe=obs(),
           multipart=[jpart("metadata", [{"flavor": "dublincore/episode", "fields": [{"id": "title", "value": "API event ${tag} via POST"}]}])])
    s.get("get-after-post", e)
    s.step("metadata-delete", "DELETE", e + "/metadata", headers=JSON, query={"type": "dublincore/episode"}, expect=[204, 400, 403, 404], observe=obs())
    s.get("acl", e + "/acl")
    s.step("acl-add", "POST", e + "/acl/read", headers=JSON, expect=[200, 204], observe=obs(), multipart=[part("role", "ROLE_API_ADDED")]) if False else \
        s.step("acl-add", "POST", e + "/acl/read", headers=JSON, form={"allow": "true", "role": "ROLE_API_ADDED"}, expect=[200, 204, 400], observe=obs())
    s.get("acl-after-add", e + "/acl")
    s.step("acl-remove", "DELETE", e + "/acl/read/ROLE_API_ADDED", headers=JSON, expect=[200, 204, 404], observe=obs())
    s.step("acl-replace", "PUT", e + "/acl", headers=JSON, expect=[200, 204], observe=obs(),
           multipart=[jpart("acl", API_ACL + [{"allow": True, "role": "ROLE_REPLACED", "action": "read"}])])
    s.get("acl-after-replace", e + "/acl")
    s.get("media", e + "/media")
    s.get("publications", e + "/publications")
    s.get("publication-unknown", e + "/publications/does-not-exist", expect=404, observe=obs(()))
    s.get("scheduling-none", e + "/scheduling", expect=[204, 404], observe=obs(()))
    s.step("delete", "DELETE", e, headers=JSON, expect=[200, 204], observe=obs(()))
    s.get("get-after-delete", e, expect=404, observe=obs(()))
    s.step("delete-again", "DELETE", e, headers=JSON, expect=404, observe=obs(()))
    s.step("series-delete", "DELETE", "/api/series/${series_id}", headers=JSON, expect=[200, 204])


def events_media_update():
    s = S("api-events", "apievents-add-track", "External API: create an event without media (noop workflow), add a track later (POST /track), read media and publications, then clean up.", ["external-api", "upload", "workflow", "fast"])
    ev_rules(s)
    s.var("tag", "ocharness-api-track")
    s.fixture("clip", duration=4, size="320x240", rate=25, audio=True)
    s.step("create", "POST", "/api/events", headers=JSON, expect=201, observe=obs(("Content-Type",)), capture={"event_id": {"json": "identifier", "kind": "id"}},
           multipart=[jpart("metadata", [{"flavor": "dublincore/episode", "fields": [{"id": "title", "value": "Track event ${tag}"}]}]), jpart("acl", API_ACL),
                      jpart("processing", {"workflow": "noop", "configuration": {}})])
    wait_event(s, "wait-noop", "${event_id}")
    e = "/api/events/${event_id}"
    s.step("add-track", "POST", e + "/track", headers=JSON, expect=[200, 204], observe=obs(),
           multipart=[part("flavor", "presenter/source"), part("overwriteExisting", "true"),
                      file_part("track", fixture="clip", filename="added.mp4", content_type="video/mp4")])
    s.get("get", e, query={"withpublications": "true", "withmetadata": "true"})
    s.get("publications", e + "/publications")
    s.get("media", e + "/media")
    s.step("delete", "DELETE", e, headers=JSON, expect=[200, 204], observe=obs(()))
    s.get("get-after-delete", e, expect=404, observe=obs(()))


def workflows_api():
    s = S("api-events", "apiworkflows-lifecycle", "External API workflow instances: start a workflow on an existing event, read, update (pause/resume style state), cancel, error cases.", ["external-api", "workflow"])
    ev_rules(s)
    wf_rules(s)
    s.var("tag", "ocharness-api-workflows")
    s.fixture("clip", duration=3, size="160x120", rate=10, audio=False)
    s.step("create-event", "POST", "/api/events", headers=JSON, expect=201, capture={"event_id": {"json": "identifier", "kind": "id"}},
           multipart=[jpart("metadata", [{"flavor": "dublincore/episode", "fields": [{"id": "title", "value": "Workflow event ${tag}"}]}]), jpart("acl", API_ACL),
                      jpart("processing", {"workflow": "publish-uploaded-assets", "configuration": {}}), file_part("presenter", fixture="clip", filename="p.mp4", content_type="video/mp4")])
    wait_event(s, "wait-first", "${event_id}")
    s.step("start", "POST", "/api/workflows", headers=JSON, form={"event_identifier": "${event_id}", "workflow_definition_identifier": "republish-metadata", "configuration": json.dumps({"test": "1"}), "withoperations": "true", "withconfiguration": "true"},
           expect=[201, 200], observe=obs(), capture={"workflow_id": {"json": "identifier", "kind": "id"}})
    s.get("get", "/api/workflows/${workflow_id}", query={"withoperations": "true", "withconfiguration": "true"}, expect=[200, 404])
    s.get("get-plain", "/api/workflows/${workflow_id}", expect=[200, 404])
    s.step("wait-done", "GET", "/api/workflows/${workflow_id}", headers=JSON, poll={"until": {"json": "state", "in": ["succeeded", "failed", "stopped"]}, "timeout_s": 240, "interval_s": 3}, expect=[200])
    s.get("get-after", "/api/workflows/${workflow_id}", query={"withoperations": "true", "withconfiguration": "true"})
    s.step("update-bad", "PUT", "/api/workflows/${workflow_id}", headers=JSON, form={"state": "paused"}, expect=[200, 400, 404, 409], observe=obs())
    s.step("update-missing", "PUT", "/api/workflows/9999999", headers=JSON, form={"state": "running"}, expect=[400, 404], observe=obs())
    s.get("get-unknown", "/api/workflows/9999999", expect=404, observe=obs(()))
    s.step("start-unknown-definition", "POST", "/api/workflows", headers=JSON, form={"event_identifier": "${event_id}", "workflow_definition_identifier": "no-such-workflow"}, expect=[400, 404], observe=obs())
    s.step("start-unknown-event", "POST", "/api/workflows", headers=JSON, form={"event_identifier": "does-not-exist", "workflow_definition_identifier": "noop"}, expect=[400, 404], observe=obs())
    s.step("delete-finished", "DELETE", "/api/workflows/${workflow_id}", headers=JSON, expect=[200, 204, 400, 404, 409], observe=obs())
    s.step("delete-event", "DELETE", "/api/events/${event_id}", headers=JSON, expect=[200, 204], observe=obs(()))


def misc_api():
    s = S("api-events", "api-agents-statistics-security", "External API: capture agents (empty list and unknown agent), statistics providers, security URL signing, lifecycle management (absent), listproviders.", ["external-api", "read-only"])
    s.get("agents", "/api/agents")
    s.get("agents-limit", "/api/agents", query={"limit": "1", "offset": "0", "sort": "name:ASC"})
    s.get("agent-unknown", "/api/agents/no-such-agent", expect=404, observe=obs(()))
    s.get("statistics-providers", "/api/statistics/providers")
    s.get("statistics-providers-filter", "/api/statistics/providers", query={"filter": "resourceType:episode"}, expect=[200, 400])
    s.get("statistics-provider-unknown", "/api/statistics/providers/nope", expect=404, observe=obs(()))
    s.step("statistics-query", "POST", "/api/statistics/data/query", headers=JSON, form={"data": json.dumps([])}, expect=[200, 400], observe=obs())
    s.step("statistics-export", "POST", "/api/statistics/data/export.csv", headers={"Accept": "*/*"}, form={"data": json.dumps([]), "limit": "10", "offset": "0"}, expect=[200, 400, 404, 500], observe={"headers": ["Content-Type"], "body": "none"},
           desc="Missing from contract/endpoints.yaml (reported). The 400 text names class-loader instances, so only status and type are compared.")
    s.step("sign-no-body", "POST", "/api/security/sign", headers=JSON, form={"url": "http://localhost:8080/static/x.mp4"}, expect=[200, 400, 500], observe=obs(()))
    s.step("sign-bad", "POST", "/api/security/sign", headers=JSON, form={}, expect=[400], observe=obs(()))
    s.get("lifecycle-policies", "/api/lifecyclemanagement/policies", expect=[200, 404], observe=obs(()))
    s.get("lifecycle-actions", "/api/lifecyclemanagement/policies/actions", expect=[200, 404], observe=obs(()))
    s.get("lifecycle-timings", "/api/lifecyclemanagement/policies/timings", expect=[200, 404], observe=obs(()))
    s.get("lifecycle-targettypes", "/api/lifecyclemanagement/policies/targettypes", expect=[200, 404], observe=obs(()))
    s.get("playlists", "/api/playlists", query={"limit": "2", "offset": "0", "sort": "updated:DESC"}, observe={"headers": ["Content-Type"], "body": "none"})
    s.get("playlist-unknown", "/api/playlists/00000000-0000-0000-0000-000000000000", expect=404, observe=obs(()))
