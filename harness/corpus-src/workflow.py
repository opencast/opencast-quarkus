"""Area workflow: running shipped workflows through the Admin UI task dialog, the failure path with workflow actions, and processing-state transitions."""
import json
from lib import S, obs, JSON, part, jpart, regex_id, UUID_RX, API_ACL, file_part, wait_event, MEDIA
from publish import encode_rules


def build():
    utility_tasks()
    failure_path()


def utility_tasks():
    s = S("workflow", "workflow-admin-tasks", "Start shipped workflows on uploaded events through the Admin UI task dialog (POST /admin-ng/tasks/new): duplicate-event, copy-event-to-series, fast; "
          "check the resulting events, workflow listings and states.", ["workflow", "admin-ui", "shipped-workflows", "upload"])
    encode_rules(s)
    s.rule("task-workflow-ids", "json-epoch", "tasks/new answers with the numeric ids of the workflow instances it started; event workflow lists carry them too (database sequence).", paths=["[*]", "results[*].id"])
    s.var("tag", "ocharness-tasks")
    s.fixture("clip", duration=3, size="160x120", rate=10, audio=True)
    s.step("series", "POST", "/api/series", headers=JSON, expect=201, capture={"series_id": {"json": "identifier", "kind": "id"}},
           multipart=[jpart("metadata", [{"flavor": "dublincore/series", "fields": [{"id": "title", "value": "Target series ${tag}"}]}]), jpart("acl", API_ACL)])
    s.step("create", "POST", "/api/events", headers=JSON, expect=201, capture={"event_id": {"json": "identifier", "kind": "id"}},
           multipart=[jpart("metadata", [{"flavor": "dublincore/episode", "fields": [{"id": "title", "value": "Task source ${tag}"}]}]), jpart("acl", API_ACL),
                      jpart("processing", {"workflow": "publish-uploaded-assets", "configuration": {}}), file_part("presenter", fixture="clip", filename="p.mp4", content_type="video/mp4")])
    wait_event(s, "wait-source", "${event_id}")
    s.get("task-workflows", "/admin-ng/tasks/processing.json", query={"tags": "archive"})
    s.step("duplicate", "POST", "/admin-ng/tasks/new", form={"metadata": json.dumps({"workflow": "duplicate-event", "configuration": {"${event_id}": {"numberOfEvents": "2", "mpTitle": "Dup ${tag}", "seriesId": "", "noCopySuffix": "false"}}})},
           expect=[200, 201, 204], observe=obs())
    s.step("wait-duplicates", "GET", "/admin-ng/event/events.json", headers=JSON, query={"filter": "textFilter:Dup ${tag}"},
           poll={"until": {"json": "count", "equals": 2}, "timeout_s": 180, "interval_s": 3}, observe=None)
    s.step("duplicate-ids", "GET", "/admin-ng/event/events.json", headers=JSON, query={"filter": "textFilter:Dup ${tag}", "sort": "title:ASC"},
           capture={"dup1": {"json": "results[0].id", "kind": "id"}, "dup2": {"json": "results[1].id", "kind": "id"}}, observe=None)
    wait_event(s, "wait-dup1", "${dup1}")
    wait_event(s, "wait-dup2", "${dup2}")
    # compared only now: the listing shows PROCESSED / ARCHIVE once the duplicates' own workflows have finished (right after they appear it is still PENDING)
    s.get("duplicates", "/admin-ng/event/events.json", query={"filter": "textFilter:Dup ${tag}", "sort": "title:ASC"})
    s.step("wait-duplicate-workflow", "GET", "/workflow/mediaPackage/${event_id}/hasActiveWorkflows", headers={"Accept": "*/*"}, desc="The duplicate workflow instance on the source event must have finished before the next one can start (internal endpoint, used only as a wait condition).",
           poll={"until": {"regex": "^\\s*(false)\\s*$", "group": 1, "equals": "false"}, "timeout_s": 180, "interval_s": 3}, observe=None)
    s.step("copy-to-series", "POST", "/admin-ng/tasks/new", form={"metadata": json.dumps({"workflow": "copy-event-to-series", "configuration": {"${event_id}": {"numberOfEvents": "1", "noSuffix": "true", "setSeriesId": "${series_id}"}}})},
           expect=[200, 201, 204], observe=obs())
    s.step("wait-copy", "GET", "/api/events", headers=JSON, query={"filter": "is_part_of:${series_id}"}, poll={"until": {"json": "[0].identifier", "exists": True}, "timeout_s": 180, "interval_s": 3}, observe=None)
    s.get("series-events", "/api/events", query={"filter": "is_part_of:${series_id}", "sort": "title:ASC"})
    s.step("copy-id", "GET", "/api/events", headers=JSON, query={"filter": "is_part_of:${series_id}"}, capture={"copy_id": {"json": "[0].identifier", "kind": "id"}}, observe=None)
    s.get("copy", "/api/events/${copy_id}")
    s.step("wait-copy-started", "GET", "/admin-ng/event/${event_id}/workflows.json", headers=JSON, poll={"until": {"json": "count", "equals": 3}, "timeout_s": 60, "interval_s": 2}, observe=None)
    s.step("wait-copy-workflow", "GET", "/workflow/mediaPackage/${event_id}/hasActiveWorkflows", headers={"Accept": "*/*"}, poll={"until": {"regex": "^\\s*(false)\\s*$", "group": 1, "equals": "false"}, "timeout_s": 180, "interval_s": 3}, observe=None)
    s.step("run-fast", "POST", "/admin-ng/tasks/new", form={"metadata": json.dumps({"workflow": "fast", "configuration": {"${event_id}": {"straightToPublishing": "true"}}})}, expect=[200, 201, 204], observe=obs())
    s.step("wait-fast-started", "GET", "/admin-ng/event/${event_id}/workflows.json", headers=JSON, poll={"until": {"json": "count", "equals": 4}, "timeout_s": 60, "interval_s": 2}, observe=None)
    wait_event(s, "wait-fast", "${event_id}", timeout=400)
    s.get("source-after-fast", "/api/events/${event_id}", query={"withpublications": "true"})
    s.get("source-workflows", "/admin-ng/event/${event_id}/workflows.json")
    s.step("cleanup-ids", "GET", "/admin-ng/event/events.json", headers=JSON, query={"filter": "textFilter:${tag}"}, observe=None)
    s.step("delete-multi", "POST", "/admin-ng/event/deleteEvents", json=["${dup1}", "${dup2}", "${copy_id}", "${event_id}"], expect=[200], observe=obs())
    s.step("wait-deleted", "GET", "/admin-ng/event/events.json", headers=JSON, query={"filter": "textFilter:${tag}"}, poll={"until": {"json": "count", "equals": 0}, "timeout_s": 240, "interval_s": 3}, observe=obs())
    s.step("series-delete", "DELETE", "/api/series/${series_id}", headers=JSON, expect=[200, 204], observe=obs(()))


def failure_path():
    s = S("workflow", "workflow-failure-path", "A workflow that fails (the inspect operation rejects a text file uploaded as video): FAILED processing state, error list and error details, "
          "workflow actions (retry, stop), deleting the failed workflow instance and the event.", ["workflow", "errors", "upload", "admin-ui"])
    s.rule("workflow-ids", "json-epoch", "Numeric workflow / operation / incident ids (database sequence).", paths=["results[*].id", "[*].id", "[*].identifier", "operations[*].identifier"])
    s.var("tag", "ocharness-failing")
    s.step("create", "POST", "/api/events", headers=JSON, expect=201, capture={"event_id": {"json": "identifier", "kind": "id"}},
           multipart=[jpart("metadata", [{"flavor": "dublincore/episode", "fields": [{"id": "title", "value": "Failing ${tag}"}]}]), jpart("acl", API_ACL),
                      jpart("processing", {"workflow": "fast", "configuration": {}}), file_part("presenter", file=MEDIA + "notes.txt", filename="broken.mp4", content_type="video/mp4")])
    wait_event(s, "wait-failed", "${event_id}", state="FAILED", timeout=240)
    e = "/admin-ng/event/${event_id}"
    s.get("event", "/api/events/${event_id}")
    s.get("admin-event", e)
    s.get("admin-list-failed", "/admin-ng/event/events.json", query={"filter": "textFilter:${tag},status:EVENTS.EVENTS.STATUS.PROCESSING_FAILURE"})
    s.step("workflows", "GET", e + "/workflows.json", headers=JSON, observe=obs(), capture={"workflow_id": {"json": "results[0].id", "kind": "id"}})
    s.get("workflow", e + "/workflows/${workflow_id}.json")
    s.get("operations", e + "/workflows/${workflow_id}/operations.json")
    s.step("errors", "GET", e + "/workflows/${workflow_id}/errors.json", headers=JSON, observe=obs(), capture={"error_id": {"json": "[0].id", "kind": "id", "optional": True}})
    s.get("error-one", e + "/workflows/${workflow_id}/errors/${error_id}.json", expect=[200, 404])
    s.get("api-workflow", "/api/workflows/${workflow_id}", query={"withoperations": "true", "withconfiguration": "true"})
    s.step("action-retry", "PUT", e + "/workflows/${workflow_id}/action/RETRY", json={"action": "RETRY", "id": "${event_id}", "wfId": "${workflow_id}"}, expect=[200, 204, 400, 404, 409], observe={"headers": ["Content-Type"], "body": "text"})
    s.step("wait-failed-again", "GET", "/api/events/${event_id}", headers=JSON, poll={"until": {"json": "processing_state", "equals": "FAILED"}, "timeout_s": 240, "interval_s": 3}, observe=None)
    s.get("workflows-after-retry", e + "/workflows.json")
    s.step("action-unknown", "PUT", e + "/workflows/${workflow_id}/action/NOPE", json={"action": "NOPE"}, expect=[400, 404, 500], observe={"headers": ["Content-Type"], "body": "text"})
    s.step("delete-workflow", "DELETE", e + "/workflows/${workflow_id}", expect=[200, 204, 400, 404, 409], observe={"headers": ["Content-Type"], "body": "text"})
    s.get("workflows-final", e + "/workflows.json")
    s.step("delete", "DELETE", "/api/events/${event_id}", headers=JSON, expect=[200, 202, 204], observe=obs(()))
    s.step("wait-deleted", "GET", "/api/events/${event_id}", headers=JSON, expect=[200, 404], poll={"until": {"status": True, "equals": 404}, "timeout_s": 240, "interval_s": 3})
