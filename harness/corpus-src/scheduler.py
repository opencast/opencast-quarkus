"""Area scheduler: capture agents, scheduled events (External API, Admin UI, scheduler REST), calendars, recording status."""
import json
from lib import S, obs, JSON, part, jpart, regex_id, UUID_RX, API_ACL, EP_DC

AGENT_DROP = ["**.time-since-last-update", "**.update", "**.Update", "**.lastHeardFrom"]
START = "2099-03-02T10:00:00Z"
END = "2099-03-02T11:00:00Z"
START_MS = 4075000000000  # 2099-03-02T10:00:00Z (approx.; only used as an opaque number)


def agent_rules(s):
    s.rule("agent-update-times-xml", "xml-drop", "Same value in the XML representation.", elements=["time-since-last-update", "update"])
    s.rule("agent-update-times", "json-drop", "Last-update time of a capture agent is wall-clock (ms since last heartbeat / timestamp of the last state report).", paths=AGENT_DROP)


def build():
    agents()
    scheduled_api()
    scheduled_admin()


def agents():
    s = S("scheduler", "capture-agent-lifecycle", "Capture agent state service: register agent (state report), configuration, capabilities, recording states; lists through capture-admin, the External API and the Admin UI.", ["capture-admin", "crud"])
    agent_rules(s)
    s.d["vars"]["agent"] = {"gen": "hex8", "id": True}
    a = "agent-${agent}"
    s.step("register", "POST", "/capture-admin/agents/" + a, form={"address": "http://10.0.0.5:8081", "state": "idle"}, expect=[200], observe={"headers": ["Content-Type"], "body": "text"})
    s.get("get-json", "/capture-admin/agents/%s.json" % a, accept="*/*", observe=obs())
    s.get("get-xml", "/capture-admin/agents/%s.xml" % a, accept="*/*", observe={"headers": ["Content-Type"], "body": "xml"})
    s.step("config-set", "POST", "/capture-admin/agents/%s/configuration" % a, form={"configuration": json.dumps({"capture.device.names": "presenter,presentation", "capture.device.timezone.offset": "0", "harness": "yes"})},
           expect=[200], observe={"headers": ["Content-Type"], "body": "auto"})
    s.get("config-json", "/capture-admin/agents/%s/configuration.json" % a, accept="*/*")
    s.get("config-xml", "/capture-admin/agents/%s/configuration.xml" % a, accept="*/*", observe={"headers": ["Content-Type"], "body": "xml"})
    s.get("capabilities-json", "/capture-admin/agents/%s/capabilities.json" % a, accept="*/*")
    s.get("capabilities-xml", "/capture-admin/agents/%s/capabilities.xml" % a, accept="*/*", observe={"headers": ["Content-Type"], "body": "xml"})
    s.step("config-bad", "POST", "/capture-admin/agents/%s/configuration" % a, form={"configuration": ""}, expect=[400], observe=obs(()))
    s.step("state-update", "POST", "/capture-admin/agents/" + a, form={"address": "http://10.0.0.5:8081", "state": "capturing"}, expect=[200], observe={"body": "text"})
    s.step("state-bad", "POST", "/capture-admin/agents/" + a, form={"state": "not-a-state"}, expect=[400, 200], observe=obs(()))
    s.get("agents-json", "/capture-admin/agents.json", accept="*/*", observe=obs(("Content-Type",)))
    s.get("api-agent", "/api/agents/" + a)
    s.get("api-agents-filter", "/api/agents", query={"filter": "status:capturing", "limit": "100"}, observe=obs(("Content-Type",), body="none"))
    s.get("api-agents-inputs", "/api/agents/" + a + "/", expect=[200, 404], observe=obs(()))
    s.get("admin-agents", "/admin-ng/capture-agents/agents.json", query={"filter": "name:" + a, "sort": "name:ASC"})
    s.get("admin-agent", "/admin-ng/capture-agents/" + a)
    s.step("recording-state-set", "POST", "/capture-admin/recordings/rec-${agent}", form={"state": "capturing"}, expect=[200, 400, 404], observe={"body": "text"})
    s.get("recording-state", "/capture-admin/recordings/rec-${agent}.json", accept="*/*", expect=[200, 404])
    s.get("recording-state-xml", "/capture-admin/recordings/rec-${agent}.xml", accept="*/*", expect=[200, 404], observe={"headers": ["Content-Type"], "body": "xml"})
    s.get("recordings-list", "/capture-admin/recordings", accept="*/*", observe={"headers": ["Content-Type"], "body": "none"})
    s.step("recording-delete", "DELETE", "/capture-admin/recordings/rec-${agent}", expect=[200, 404], observe=obs(()))
    s.step("agent-delete", "DELETE", "/capture-admin/agents/" + a, expect=[200], observe=obs(()))
    s.get("get-after-delete", "/capture-admin/agents/%s.json" % a, accept="*/*", expect=404, observe=obs(()))
    s.step("delete-again", "DELETE", "/capture-admin/agents/" + a, expect=404, observe=obs(()))
    s.get("admin-agent-gone", "/admin-ng/capture-agents/" + a, expect=[404, 200], observe=obs(()))
    s.step("admin-agent-delete-unknown", "DELETE", "/admin-ng/capture-agents/" + a, expect=[404, 200, 204], observe=obs(()))


def scheduled_api():
    s = S("scheduler", "scheduler-api-event", "Scheduled event via the External API (needs a registered agent): scheduling read/update, conflict detection, scheduler REST reads (calendar, iCal, DC, technical metadata, "
          "properties, last modified, recording status), capture start/stop on the agent, deletion.", ["external-api", "scheduler", "crud"])
    agent_rules(s)
    s.rule("sort-event-sets", "json-sort", "Sets in event JSON.", paths=["publication_status", "contributor", "presenter", "subjects"])
    s.d["vars"]["agent"] = {"gen": "hex8", "id": True}
    s.var("tag", "ocharness-sched")
    a = "agent-${agent}"
    s.step("register", "POST", "/capture-admin/agents/" + a, form={"address": "http://10.0.0.6:8081", "state": "idle"}, expect=200, observe={"body": "text"})
    s.step("config", "POST", "/capture-admin/agents/%s/configuration" % a, form={"configuration": json.dumps({"capture.device.names": "default,second"})}, expect=200, observe={"body": "none"})
    sched = {"agent_id": "agent-${agent}", "start": START, "end": END, "inputs": ["default"], "agent_configuration": {"org.opencastproject.workflow.config.straightToPublishing": "true"}}
    meta = [{"flavor": "dublincore/episode", "fields": [{"id": "title", "value": "Scheduled ${tag}"}, {"id": "location", "value": "agent-${agent}"}]}]
    s.step("create", "POST", "/api/events", headers=JSON, expect=201, observe=obs(("Content-Type",)), capture={"event_id": {"json": "identifier", "kind": "id"}},
           multipart=[jpart("metadata", meta), jpart("acl", API_ACL), jpart("scheduling", sched), jpart("processing", {"workflow": "schedule-and-upload", "configuration": {"flagForCutting": "false", "flagForReview": "false", "publishToEngage": "true", "straightToPublishing": "true"}})])
    e = "/api/events/${event_id}"
    s.step("wait-indexed", "GET", e, headers=JSON, poll={"until": {"json": "identifier", "exists": True}, "timeout_s": 60, "interval_s": 2}, observe=None)
    s.get("get", e, query={"withscheduling": "true", "withmetadata": "true"})
    s.get("scheduling", e + "/scheduling")
    s.get("list-scheduled", "/api/events", query={"filter": "textFilter:${tag},status:EVENTS.EVENTS.STATUS.SCHEDULED", "withscheduling": "true"})
    s.get("list-by-location", "/api/events", query={"filter": "location:agent-${agent}"})
    s.step("conflict", "POST", "/api/events", headers=JSON, expect=[409, 400], observe=obs(),
           multipart=[jpart("metadata", [{"flavor": "dublincore/episode", "fields": [{"id": "title", "value": "Conflicting ${tag}"}, {"id": "location", "value": "agent-${agent}"}]}]), jpart("acl", API_ACL),
                      jpart("scheduling", dict(sched, start="2099-03-02T10:30:00Z", end="2099-03-02T11:30:00Z")), jpart("processing", {"workflow": "schedule-and-upload", "configuration": {}})])
    s.step("scheduling-update", "PUT", e + "/scheduling", headers=JSON, expect=[204, 200], observe=obs(),
           multipart=[jpart("scheduling", {"agent_id": "agent-${agent}", "start": "2099-03-02T12:00:00Z", "end": "2099-03-02T13:30:00Z", "inputs": ["default", "second"]})])
    s.get("scheduling-after", e + "/scheduling")
    s.step("scheduling-update-conflict-flag", "PUT", e + "/scheduling", headers=JSON, expect=[204, 200, 400], observe=obs(),
           multipart=[jpart("scheduling", {"agent_id": "agent-${agent}", "start": "2099-03-02T12:15:00Z", "end": "2099-03-02T13:45:00Z", "inputs": ["default"]}), part("allowConflict", "true")])
    # scheduler service
    s.get("rec-dc-json", "/recordings/${event_id}/dublincore.json", accept="*/*")
    s.get("rec-dc-xml", "/recordings/${event_id}/dublincore.xml", accept="*/*", observe={"headers": ["Content-Type"], "body": "xml"})
    s.get("rec-technical", "/recordings/${event_id}/technical.json", accept="*/*")
    s.get("rec-mediapackage", "/recordings/${event_id}/mediapackage.xml", accept="*/*", observe={"headers": ["Content-Type"], "body": "xml"})
    s.get("rec-workflow-properties", "/recordings/${event_id}/workflow.properties", accept="*/*", observe={"headers": ["Content-Type"], "body": "text"})
    s.get("rec-agent-properties", "/recordings/${event_id}/agent.properties", accept="*/*", observe={"headers": ["Content-Type"], "body": "text"})
    s.get("rec-lastmodified-agent", "/recordings/" + a + "/lastmodified", accept="*/*", observe={"headers": ["Content-Type"], "body": "none"})
    s.get("calendar-json", "/recordings/calendar.json", query={"agentid": a})
    s.get("calendar-json-far", "/recordings/calendar.json", query={"agentid": a, "cutoff": "5000000000000"})
    s.get("calendar-json-timestamp", "/recordings/calendar.json", query={"agentid": a, "cutoff": "5000000000000", "timestamp": "true"})
    s.get("calendar-ical", "/recordings/calendars", query={"agentid": a}, accept="text/calendar", observe={"headers": ["Content-Type"], "body": "none"})
    s.get("calendar-ical-far", "/recordings/calendars", query={"agentid": a, "cutoff": "5000000000000"}, accept="*/*", expect=[200, 304, 404], observe={"headers": ["Content-Type"], "body": "text"})
    s.get("calendar-ical-series", "/recordings/calendars", query={"seriesid": "no-such-series", "cutoff": "5000000000000"}, accept="*/*", expect=[200, 304, 404], observe={"headers": ["Content-Type"], "body": "text"})
    s.get("recordings-json", "/recordings/recordings.json", query={"agent": a}, accept="*/*")
    s.get("recordings-xml", "/recordings/recordings.xml", query={"agent": a}, accept="*/*", observe={"headers": ["Content-Type"], "body": "xml"})
    s.get("recordings-range", "/recordings/recordings.json", query={"agent": a, "startsfrom": "0", "startsto": "99999999999999"}, accept="*/*")
    s.get("conflicts-json", "/recordings/conflicts.json", query={"agent": a, "start": "4075000000000", "end": "4075003600000"}, accept="*/*")
    s.get("conflicts-typed", "/recordings/conflicts.json", query={"agent": a, "start": "4075000000000", "duration": "3600000", "rrule": "FREQ=WEEKLY;BYDAY=MO;BYHOUR=10;BYMINUTE=0", "timezone": "UTC"}, accept="*/*", expect=[200, 204, 400])
    s.get("conflicts-bad", "/recordings/conflicts.json", accept="*/*", expect=400, observe=obs(()))
    s.get("event-count", "/recordings/eventCount", query={"agent": a}, accept="*/*", expect=[200, 400], observe={"headers": ["Content-Type"], "body": "none"})
    s.get("recording-status-all", "/recordings/recordingStatus", accept="*/*", observe={"headers": ["Content-Type"], "body": "none"})
    s.step("status-set", "PUT", "/recordings/${event_id}/recordingStatus", form={"state": "capturing"}, expect=[200, 400, 404], observe={"body": "text"})
    s.get("status-get", "/recordings/${event_id}/recordingStatus", accept="*/*", expect=[200, 404], observe={"headers": ["Content-Type"], "body": "auto"})
    s.get("capture-admin-recording-json", "/capture-admin/recordings/${event_id}.json", accept="*/*", expect=[200, 404], observe=obs(("Content-Type",)))
    s.get("capture-admin-recording-xml", "/capture-admin/recordings/${event_id}.xml", accept="*/*", expect=[200, 404], observe={"headers": ["Content-Type"], "body": "xml"})
    s.get("capture-admin-recording-plain", "/capture-admin/recordings/${event_id}", accept="*/*", expect=[200, 404, 405], observe={"headers": ["Content-Type"], "body": "auto"})
    s.step("capture-admin-recording-set", "POST", "/capture-admin/recordings/${event_id}", form={"state": "uploading"}, expect=[200, 400, 404], observe={"body": "text"})
    s.get("conflicts-xml", "/recordings/conflicts.xml", query={"agent": a, "start": "4075000000000", "end": "4075003600000"}, accept="*/*", expect=[200, 204, 400], observe={"headers": ["Content-Type"], "body": "xml"})
    s.get("capture-current", "/recordings/capture/" + a, accept="*/*", expect=[200, 404, 204], observe={"body": "none"})
    s.get("capture-upcoming", "/recordings/capture/%s/upcoming" % a, accept="*/*", expect=[200, 404, 204], observe={"body": "none"})
    s.get("current-recording", "/recordings/currentRecording/" + a, accept="*/*", expect=[200, 404, 204], observe={"body": "none"})
    s.get("upcoming-recording", "/recordings/upcomingRecording/" + a, accept="*/*", expect=[200, 404, 204], observe={"headers": ["Content-Type"], "body": "none"})
    s.step("status-delete", "DELETE", "/recordings/${event_id}/recordingStatus", expect=[200, 204, 404], observe=obs(()))
    # admin UI views of the scheduled event
    s.get("admin-scheduling", "/admin-ng/event/${event_id}/scheduling.json")
    s.get("admin-event", "/admin-ng/event/${event_id}")
    s.get("admin-list-scheduled", "/admin-ng/event/events.json", query={"filter": "textFilter:${tag},status:EVENTS.EVENTS.STATUS.SCHEDULED"})
    s.step("admin-scheduling-info", "POST", "/admin-ng/event/scheduling.json", multipart=[part("eventIds", "${event_id}"), part("ignoreNonScheduled", "true")], expect=[200, 400], observe=obs())
    s.step("admin-bulk-conflicts", "POST", "/admin-ng/event/bulk/conflicts", multipart=[part("update", json.dumps([{"events": ["${event_id}"], "scheduling": {"timezone": "UTC", "start": {"hour": 12, "minute": 0}, "end": {"hour": 13, "minute": 0}, "weekday": "MO", "agentId": a}}]))],
           expect=[200, 204, 400, 409, 500], observe={"body": "none"})
    s.step("admin-scheduling-put", "PUT", "/admin-ng/event/${event_id}/scheduling", form={"scheduling": json.dumps({"agentId": a, "start": "2099-03-02T14:00:00.000Z", "end": "2099-03-02T15:00:00.000Z", "agentConfiguration": {"capture.device.names": "default", "event.location": a}})},
           expect=[200, 204, 400], observe=obs())
    s.get("admin-scheduling-after", "/admin-ng/event/${event_id}/scheduling.json")
    s.step("admin-workflows-put", "PUT", "/admin-ng/event/${event_id}/workflows", form={"configuration": json.dumps({"id": "schedule-and-upload", "configuration": {"straightToPublishing": "true", "flagForCutting": "false"}})}, expect=[200, 204, 400, 404, 500], observe=obs())
    s.get("admin-workflows-after", "/admin-ng/event/${event_id}/workflows.json", expect=[200, 404, 500])
    s.step("delete", "DELETE", e, headers=JSON, expect=[200, 204], observe=obs(()))
    s.get("scheduling-after-delete", e + "/scheduling", expect=404, observe=obs(()))
    s.get("rec-dc-after-delete", "/recordings/${event_id}/dublincore.json", accept="*/*", expect=404, observe=obs(()))
    s.step("agent-delete", "DELETE", "/capture-admin/agents/" + a, expect=200, observe=obs(()))


def scheduled_admin():
    s = S("scheduler", "scheduler-admin-event", "Scheduled events created from the Admin UI wizard (SCHEDULE_SINGLE and SCHEDULE_MULTIPLE sources), their conflict checks and cleanup.", ["admin-ui", "scheduler", "crud"])
    agent_rules(s)
    s.d["vars"]["agent"] = {"gen": "hex8", "id": True}
    s.var("tag", "ocharness-sched-admin")
    a = "agent-${agent}"
    s.step("register", "POST", "/capture-admin/agents/" + a, form={"address": "http://10.0.0.7:8081", "state": "idle"}, expect=200, observe={"body": "text"})
    s.step("config", "POST", "/capture-admin/agents/%s/configuration" % a, form={"configuration": json.dumps({"capture.device.names": "default"})}, expect=200, observe={"body": "none"})
    s.get("new-metadata", "/admin-ng/event/new/metadata")
    base = {"metadata": [dict(EP_DC, fields=[{"id": "title", "value": "Admin scheduled ${tag}", "type": "text"}])],
            "processing": {"workflow": "schedule-and-upload", "configuration": {"flagForCutting": "false", "flagForReview": "false", "publishToEngage": "true", "straightToPublishing": "true"}},
            "access": {"acl": {"ace": [{"action": "read", "allow": True, "role": "ROLE_ADMIN"}, {"action": "write", "allow": True, "role": "ROLE_ADMIN"}]}},
            "assets": {"workflow": "publish-uploaded-assets", "options": []}}
    single = dict(base, source={"type": "SCHEDULE_SINGLE", "metadata": {"start": "2099-04-06T08:00:00.000Z", "device": a, "inputs": "default", "end": "2099-04-06T09:00:00.000Z", "duration": "3600000"}})
    s.step("conflicts-before", "POST", "/admin-ng/event/new/conflicts", form={"metadata": json.dumps({"device": a, "start": "2099-04-06T08:00:00.000Z", "end": "2099-04-06T09:00:00.000Z", "duration": "3600000"})}, expect=[200, 204, 409, 400], observe=obs())
    s.step("create-single", "POST", "/admin-ng/event/new", multipart=[part("metadata", json.dumps(single))], expect=[200, 201], observe={"body": "none"})
    s.step("conflicts-after", "POST", "/admin-ng/event/new/conflicts", form={"metadata": json.dumps({"device": a, "start": "2099-04-06T08:30:00.000Z", "end": "2099-04-06T09:30:00.000Z", "duration": "3600000"})}, expect=[200, 204, 409, 400], observe=obs())
    multiple = dict(base, metadata=[dict(EP_DC, fields=[{"id": "title", "value": "Admin recurring ${tag}", "type": "text"}])],
                    source={"type": "SCHEDULE_MULTIPLE", "metadata": {"start": "2099-05-04T07:00:00.000Z", "device": a, "inputs": "default", "end": "2099-05-18T08:00:00.000Z", "duration": "3600000", "rrule": "FREQ=WEEKLY;BYDAY=MO;BYHOUR=7;BYMINUTE=0"}})
    s.step("create-multiple", "POST", "/admin-ng/event/new", multipart=[part("metadata", json.dumps(multiple))], expect=[200, 201], observe={"body": "none"})
    s.step("wait-indexed", "GET", "/admin-ng/event/events.json", headers=JSON, query={"filter": "textFilter:${tag}"}, poll={"until": {"json": "count", "equals": 4}, "timeout_s": 90, "interval_s": 3}, observe=None)
    s.rule("delete-result-sets", "json-sort", "The id lists of the bulk delete answer are sets.", paths=["ok", "accepted", "badRequest", "notFound", "error", "unauthorized"])
    s.rule("event-table-order", "json-sort", "Rows of the event table come in no defined order when the sort key ties; sorted by title and start date.", paths=["results"], by=["title", "start_date"])
    s.get("list", "/admin-ng/event/events.json", query={"filter": "textFilter:${tag}", "sort": "date:ASC"})
    s.get("list-agent", "/admin-ng/event/events.json", query={"filter": "location:" + a, "sort": "date:ASC"})
    s.get("list-recordings-view", "/admin-ng/capture-agents/agents.json", query={"filter": "name:" + a})
    s.get("calendar-json", "/recordings/calendar.json", query={"agentid": a})
    s.step("delete-all", "GET", "/admin-ng/event/events.json", headers=JSON, query={"filter": "textFilter:${tag}", "sort": "title:ASC"}, capture={"e0": {"json": "results[0].id", "kind": "id"}, "e1": {"json": "results[1].id", "kind": "id"},
           "e2": {"json": "results[2].id", "kind": "id"}, "e3": {"json": "results[3].id", "kind": "id"}}, observe=None)
    s.step("delete-multi", "POST", "/admin-ng/event/deleteEvents", json=["${e0}", "${e1}", "${e2}", "${e3}"], expect=[200], observe=obs())
    s.get("list-after", "/admin-ng/event/events.json", query={"filter": "textFilter:${tag}"})
    s.step("agent-delete", "DELETE", "/capture-admin/agents/" + a, expect=200, observe=obs(()))
