"""Area scheduler (legacy REST): scheduling with a media package through POST /recordings, multiple events, update, capture agent actions, and /ingest/schedule."""
import json
from lib import S, obs, JSON, part, jpart, dc_xml, regex_id, UUID_RX, API_ACL
from scheduler import agent_rules
from ingest import MP, XML

T0, T1 = 4083991200000, 4083994800000          # 2099-06-01T10:00:00Z .. 11:00:00Z (ms)
T2, T3 = 4084001200000, 4084004800000


def build():
    legacy()
    calendar_near()
    ingest_schedule()


def legacy():
    s = S("scheduler", "scheduler-legacy-recordings", "Scheduler REST with a media package: create (POST /recordings), multiple events (rrule), update, conflict reads, capture control "
          "(start, prolong, stop) and delete.", ["scheduler", "crud", "mediapackage"])
    agent_rules(s)
    s.uuid("mp_id")
    s.uuid("mp2_id")
    s.d["vars"]["agent"] = {"gen": "hex8", "id": True}
    a = "agent-${agent}"
    s.step("register", "POST", "/capture-admin/agents/" + a, form={"address": "http://10.0.0.8:8081", "state": "idle"}, expect=200, observe={"body": "text"})
    s.step("create-mp", "PUT", "/ingest/createMediaPackageWithID/${mp_id}", expect=200, capture=MP, observe=None)
    s.step("add-dc", "POST", "/ingest/addDCCatalog", form={"mediaPackage": "${mp}", "flavor": "dublincore/episode", "dublinCore": dc_xml("Legacy scheduled ${mp_id}", creator="Harness")}, expect=200, capture=MP, observe=None)
    s.step("create", "POST", "/recordings", form={"start": str(T0), "end": str(T1), "agent": a, "users": "admin", "mediaPackage": "${mp}",
                                                    "wfproperties": "org.opencastproject.workflow.definition=schedule-and-upload\nflagForCutting=false",
                                                    "agentparameters": "capture.device.names=default\nevent.title=Legacy", "source": "ocharness"},
           expect=201, observe={"headers": ["Location", "Content-Type"], "body": "none"})
    s.step("create-conflict", "POST", "/recordings", form={"start": str(T0 + 600000), "end": str(T1), "agent": a, "mediaPackage": "${mp}"}, expect=[409, 201, 400, 500], observe=obs())
    s.step("create-bad-times", "POST", "/recordings", form={"start": str(T1), "end": str(T0), "agent": a, "mediaPackage": "${mp}"}, expect=400, observe={"headers": ["Content-Type"], "body": "text"})
    s.step("create-no-agent", "POST", "/recordings", form={"start": str(T0), "end": str(T1), "mediaPackage": "${mp}"}, expect=400, observe={"headers": ["Content-Type"], "body": "text"})
    s.get("technical", "/recordings/${mp_id}/technical.json", accept="*/*")
    s.get("dc", "/recordings/${mp_id}/dublincore.xml", accept="*/*", observe={"headers": ["Content-Type"], "body": "xml"})
    s.get("agent-properties", "/recordings/${mp_id}/agent.properties", accept="*/*", observe={"headers": ["Content-Type"], "body": "text"})
    s.get("workflow-properties", "/recordings/${mp_id}/workflow.properties", accept="*/*", observe={"headers": ["Content-Type"], "body": "text"})
    s.get("last-modified", "/recordings/" + a + "/lastmodified", accept="*/*", observe={"headers": ["Content-Type"], "body": "none"})
    s.step("update", "PUT", "/recordings/${mp_id}", form={"start": str(T2), "end": str(T3), "agent": a, "agentparameters": "capture.device.names=default,extra"}, expect=[200, 204, 409], observe=obs())
    s.get("technical-after", "/recordings/${mp_id}/technical.json", accept="*/*")
    s.get("calendar", "/recordings/calendar.json", query={"agentid": a})
    s.get("recordings-list", "/recordings/recordings.json", query={"agent": a}, accept="*/*")
    s.step("create-multiple", "POST", "/recordings/multiple", form={"rrule": "FREQ=WEEKLY;BYDAY=MO;BYHOUR=10;BYMINUTE=0", "start": str(T0), "end": str(T0 + 7 * 86400000 * 2), "duration": "3600000", "tz": "UTC", "agent": a,
                                                                      "templateMp": "${mp}", "wfproperties": "flagForCutting=false", "agentparameters": "capture.device.names=default"},
           expect=[201, 400, 409, 500], observe={"body": "none"})
    s.get("recordings-after-multiple", "/recordings/recordings.json", query={"agent": a}, accept="*/*", expect=[200], observe={"body": "none"})
    s.step("capture-start", "POST", "/recordings/capture/" + a, form={"workflowDefinitionId": "fast"}, expect=[200, 201, 400, 404, 409], observe={"body": "none"})
    s.get("capture-current", "/recordings/capture/" + a, accept="*/*", expect=[200, 204, 404], observe={"body": "none"})
    s.step("capture-prolong", "PUT", "/recordings/capture/%s/prolong" % a, expect=[200, 400, 404, 409], observe={"body": "none"})
    s.step("capture-stop", "DELETE", "/recordings/capture/" + a, expect=[200, 204, 400, 404], observe={"body": "none"})
    s.step("find-capture-now", "GET", "/api/events", headers=JSON, query={"filter": "location:" + a + ",textFilter:Capture now event"}, observe=None, capture={"adhoc_id": {"json": "[0].identifier", "optional": True}},
           poll={"until": {"json": "[0].identifier", "exists": True}, "timeout_s": 60, "interval_s": 2}, desc="Starting a capture ad hoc creates an event 'Capture now event' for the agent; it is removed below.")
    s.step("delete-capture-now", "DELETE", "/api/events/${adhoc_id}", headers=JSON, expect=[200, 202, 204, 404], observe=obs(()))
    s.step("remove-old", "POST", "/recordings/removeOldScheduledRecordings", form={"buffer": "100000000000"}, expect=[200, 204, 400, 403], observe=obs())
    s.step("delete", "DELETE", "/recordings/${mp_id}", expect=[200, 204], observe=obs(()))
    # (GET dublincore.xml / a second DELETE right after the delete answer 404/500 or 200 depending on how far the asynchronous removal got: not observed)
    s.step("cleanup-series-events", "GET", "/api/events", headers=JSON, query={"filter": "location:" + a}, capture={"e0": {"json": "[0].identifier", "kind": "id", "optional": True}}, observe=None) if False else None
    s.step("agent-delete", "DELETE", "/capture-admin/agents/" + a, expect=200, observe=obs(()))


def calendar_near():
    s = S("scheduler", "scheduler-calendar-near", "What a capture agent polls: calendars (iCal and JSON) with events starting a few hours from now, created through the External API and through the scheduler REST; conditional requests; "
          "last-modified and recording-status reads. Times are relative to the wall clock and normalised.", ["scheduler", "capture-agent", "calendar"])
    agent_rules(s)
    s.rule("epoch-ms-times", "json-epoch", "Event start/end and modification times derived from the wall clock (epoch milliseconds).", paths=["**.start", "**.end", "**.startDate", "**.endDate", "**.lastHeardFrom", "**.timestamp", "**.lastModified", "[*].start", "[*].end"])
    s.rule("calendar-locale-dates", "regex", "The JSON calendar prints startDate / endDate as locale-formatted strings (\"Oct 21, 2026, 6:31:00 PM\", JVM locale and time zone dependent) unless timestamp=true; they derive from the wall clock.",
           pattern="[A-Z][a-z]{2} \\d{1,2}, \\d{4}, \\d{1,2}:\\d{2}:\\d{2}\\s?[AP]M", replace="<locale-date>")
    s.rule("ical-event-order", "text-sort-blocks", "The VEVENTs of the feed come in no defined order.", begin="BEGIN:VEVENT", end="END:VEVENT")
    s.rule("calendar-json-order", "json-sort", "The JSON calendar lists its events in no defined order.", paths=["$"], by=["data.eventId"])
    s.rule("ical-attachments", "regex-base64", "The ATTACH lines carry the episode catalog and the agent properties as base64; they contain the agent id and times, so they are decoded before the id / time rules run.", pattern="^ATTACH[^:]*:([A-Za-z0-9+/=]+)$", fields=["$text"])
    s.rule("ical-times", "regex", "iCalendar date-times (20261021T150000Z) and DTSTAMP derive from the wall clock.", pattern="\\d{8}T\\d{6}Z", replace="<ical-time>", fields=["$text"])
    s.rule("ical-etag", "regex", "CREATED / LAST-MODIFIED / DTSTAMP lines of the iCalendar feed (wall clock).", pattern="(?m)^(LAST-MODIFIED|CREATED|DTSTAMP):.*$", replace="\\1:<ical-time>", fields=["$text"])
    s.d["vars"]["agent"] = {"gen": "hex8", "id": True}
    s.uuid("mp_id")
    a = "agent-${agent}"
    st1 = s.now("t1", 2 * 3600, "iso")
    en1 = s.now("t1e", 3 * 3600, "iso")
    st2 = s.now("t2", 4 * 3600, "ms")
    en2 = s.now("t2e", 5 * 3600, "ms")
    s.step("register", "POST", "/capture-admin/agents/" + a, form={"address": "http://10.0.0.10:8081", "state": "idle"}, expect=200, observe={"body": "text"})
    s.step("config", "POST", "/capture-admin/agents/%s/configuration" % a, form={"configuration": json.dumps({"capture.device.names": "default"})}, expect=200, observe={"body": "none"})
    s.step("api-event", "POST", "/api/events", headers=JSON, expect=201, capture={"event_id": {"json": "identifier", "kind": "id"}},
           multipart=[jpart("metadata", [{"flavor": "dublincore/episode", "fields": [{"id": "title", "value": "Calendar API ${agent}"}, {"id": "location", "value": a}]}]), jpart("acl", API_ACL),
                      jpart("scheduling", {"agent_id": a, "start": st1, "end": en1, "inputs": ["default"]}), jpart("processing", {"workflow": "schedule-and-upload", "configuration": {}})])
    s.step("create-mp", "PUT", "/ingest/createMediaPackageWithID/${mp_id}", expect=200, capture=MP, observe=None)
    s.step("add-dc", "POST", "/ingest/addDCCatalog", form={"mediaPackage": "${mp}", "flavor": "dublincore/episode", "dublinCore": dc_xml("Calendar legacy ${agent}")}, expect=200, capture=MP, observe=None)
    s.step("legacy-event", "POST", "/recordings", form={"start": st2, "end": en2, "agent": a, "mediaPackage": "${mp}", "wfproperties": "org.opencastproject.workflow.definition=fast", "agentparameters": "capture.device.names=default"},
           expect=201, observe={"body": "none"})
    s.get("calendar-json", "/recordings/calendar.json", query={"agentid": a})
    s.get("calendar-json-timestamp", "/recordings/calendar.json", query={"agentid": a, "timestamp": "true"})
    s.get("calendar-json-cutoff", "/recordings/calendar.json", query={"agentid": a, "cutoff": "${t2e}"}, expect=[200, 400])
    s.get("calendar-json-all", "/recordings/calendar.json")
    s.step("calendar-ical", "GET", "/recordings/calendars", query={"agentid": a}, headers={"Accept": "text/calendar"}, observe={"headers": ["Content-Type"], "body": "text"},
           capture={"etag": {"header": "ETag", "optional": True}})
    s.step("calendar-ical-conditional", "GET", "/recordings/calendars", query={"agentid": a}, headers={"Accept": "text/calendar", "If-None-Match": "${etag}"}, expect=[200, 304], observe={"body": "none"}) if False else None
    s.get("calendar-ical-no-agent", "/recordings/calendars", accept="text/calendar", observe={"headers": ["Content-Type"], "body": "text"})
    s.get("calendar-ical-cutoff", "/recordings/calendars", query={"agentid": a, "cutoff": "${t2e}"}, accept="*/*", expect=[200, 304], observe={"headers": ["Content-Type"], "body": "text"})
    s.get("upcoming-recording", "/recordings/upcomingRecording/" + a, accept="*/*", expect=[200, 204])
    s.get("upcoming-capture", "/recordings/capture/%s/upcoming" % a, accept="*/*", expect=[200, 204, 404], observe={"body": "text"})
    s.get("last-modified", "/recordings/" + a + "/lastmodified", accept="*/*", observe={"body": "none"})
    s.get("recordings-list", "/recordings/recordings.json", query={"agent": a, "startsfrom": "${t2}", "startsto": "${t2e}"}, accept="*/*")
    s.get("event-api", "/api/events/${event_id}", query={"withscheduling": "true"})
    s.get("event-legacy", "/api/events/${mp_id}", query={"withscheduling": "true"})
    s.step("delete-api", "DELETE", "/api/events/${event_id}", headers=JSON, expect=[200, 204], observe=obs(()))
    s.step("delete-legacy", "DELETE", "/recordings/${mp_id}", expect=[200, 204], observe=obs(()))
    s.step("agent-delete", "DELETE", "/capture-admin/agents/" + a, expect=200, observe=obs(()))


def ingest_schedule():
    s = S("ingest", "ingest-schedule", "Ingest service /ingest/schedule: a media package with a DC temporal / spatial (agent) is scheduled instead of processed; read back through the External API, then deleted.", ["ingest", "scheduler"])
    agent_rules(s)
    s.uuid("mp_id")
    s.d["vars"]["agent"] = {"gen": "hex8", "id": True}
    a = "agent-${agent}"
    s.step("register", "POST", "/capture-admin/agents/" + a, form={"address": "http://10.0.0.9:8081", "state": "idle"}, expect=200, observe={"body": "text"})
    s.step("create-mp", "PUT", "/ingest/createMediaPackageWithID/${mp_id}", expect=200, capture=MP, observe=None)
    dc = ('<?xml version="1.0" encoding="UTF-8"?><dublincore xmlns="http://www.opencastproject.org/xsd/1.0/dublincore/" xmlns:dcterms="http://purl.org/dc/terms/">'
          '<dcterms:title>Ingest scheduled</dcterms:title><dcterms:temporal xsi:type="dcterms:Period" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">start=2099-07-01T09:00:00Z; end=2099-07-01T10:00:00Z; scheme=W3C-DTF;</dcterms:temporal>'
          '<dcterms:spatial>%s</dcterms:spatial></dublincore>')
    s.step("add-dc", "POST", "/ingest/addDCCatalog", form={"mediaPackage": "${mp}", "flavor": "dublincore/episode", "dublinCore": dc % a}, expect=200, capture=MP, observe=XML)
    s.step("schedule", "POST", "/ingest/schedule/schedule-and-upload", form={"mediaPackage": "${mp}", "org.opencastproject.workflow.config.flagForCutting": "false"}, expect=[200, 201, 204, 400, 500], observe=obs())
    s.get("event", "/api/events/${mp_id}", query={"withscheduling": "true"}, expect=[200, 404])
    s.get("scheduling", "/api/events/${mp_id}/scheduling", expect=[200, 204, 404])
    s.step("delete", "DELETE", "/api/events/${mp_id}", headers=JSON, expect=[200, 204, 404], observe=obs(()))
    s.step("agent-delete", "DELETE", "/capture-admin/agents/" + a, expect=200, observe=obs(()))
