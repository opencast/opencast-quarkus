"""Area ingest: the ingest service REST API, step by step and in one call, zipped packages, scheduling, errors."""
import json
from lib import S, obs, JSON, part, regex_id, UUID_RX, file_part, MEDIA, dc_xml, wait_event, acl_xml

MP = {"mp": {"regex": "(?s)^(.*)$", "group": 1}}
XML = {"headers": ["Content-Type"], "body": "xml"}


def mp_step(s, id, method, path, parts=None, form=None, **kw):
    """A step that returns an updated media package and keeps it in ${mp}."""
    f = dict(form or {})
    f["mediaPackage"] = "${mp}"
    if parts is None:
        return s.step(id, method, path, form=f, expect=kw.pop("expect", 200), capture=MP, observe=kw.pop("observe", XML), **kw)
    return s.step(id, method, path, multipart=[part("mediaPackage", "${mp}")] + parts, expect=kw.pop("expect", 200), capture=MP, observe=kw.pop("observe", XML), **kw)


def build():
    studio_flow()
    step_by_step()
    one_call()
    zipped()
    errors()


def step_by_step():
    s = S("ingest", "ingest-step-by-step", "Ingest REST API step by step: create a media package with a given id, add DC catalog, catalog, attachment, track (upload and by URL), partial track, then ingest with the noop workflow "
          "and read the result. Mirrors the calls of a capture agent / Studio / an integration.", ["ingest", "mediapackage", "upload"])
    s.uuid("mp_id")
    from publish import encode_rules
    encode_rules(s)
    s.var("tag", "ocharness-ingest-steps")
    s.fixture("clip", duration=3, size="160x120", rate=10, audio=True)
    s.fixture("audio", duration=2, video=False, audio=True, container="m4a", audio_codec="aac")
    s.step("create-with-id", "PUT", "/ingest/createMediaPackageWithID/${mp_id}", expect=200, capture=MP, observe=XML)
    mp_step(s, "add-dc", "POST", "/ingest/addDCCatalog", form={"dublinCore": dc_xml("Ingest steps ${tag}", creator="Harness", subject="ingest"), "flavor": "dublincore/episode"})
    mp_step(s, "add-attachment", "POST", "/ingest/addAttachment", parts=[part("flavor", "attachment/notes"), file_part("BODY", file=MEDIA + "notes.txt", filename="notes.txt", content_type="text/plain")])
    mp_step(s, "add-catalog", "POST", "/ingest/addCatalog", parts=[part("flavor", "other/xmlcatalog"), file_part("BODY", file=MEDIA + "series-dc.xml", filename="series.xml", content_type="text/xml")])
    mp_step(s, "add-track", "POST", "/ingest/addTrack", parts=[part("flavor", "presenter/source"), part("tags", "archive,engage-download"), file_part("BODY", fixture="clip", filename="presenter.mp4", content_type="video/mp4")])
    s.step("track-ids", "GET", "/ingest/createMediaPackage", headers={"Accept": "*/*"}, observe=None) if False else None
    mp_step(s, "add-track-audio", "POST", "/ingest/addTrack", parts=[part("flavor", "audio/source"), file_part("BODY", fixture="audio", filename="audio.m4a", content_type="audio/mp4")])
    mp_step(s, "add-attachment-url", "POST", "/ingest/addAttachment", form={"flavor": "attachment/fromurl", "url": "${base_url}/login.html", "tags": "archive"})
    mp_step(s, "add-catalog-url", "POST", "/ingest/addCatalog", form={"flavor": "other/jsoncatalog", "url": "${base_url}/ui/config/ltitools/config.json"})
    mp_step(s, "add-track-url", "POST", "/ingest/addTrack", form={"flavor": "presenter/url", "url": "${base_url}/ui/config/paella8/default_preview_landscape.jpg"})
    mp_step(s, "add-partial-track", "POST", "/ingest/addPartialTrack", parts=[part("flavor", "presentation/source"), part("startTime", "0"), file_part("BODY", fixture="clip", filename="presentation.mp4", content_type="video/mp4")])
    s.step("track-id", "POST", "/ingest/addAttachment", form={"mediaPackage": "${mp}", "flavor": "attachment/idprobe", "url": "${base_url}/login.html"}, expect=200, observe=None,
           capture={"track_id": {"regex": "<track id=\"([0-9a-f-]{36})\"[^>]*type=\"presenter/source\"", "group": 1, "kind": "id"}})
    s.get("wfr-element", "/files/mediapackage/${mp_id}/${track_id}", accept="*/*", observe={"headers": ["Content-Type"], "body": "none"}, expect=[200, 404])
    s.get("wfr-element-named", "/files/mediapackage/${mp_id}/${track_id}/presenter.mp4", accept="*/*", observe={"headers": ["Content-Type"], "body": "none"}, expect=[200, 404])
    s.step("wfr-range", "GET", "/files/mediapackage/${mp_id}/${track_id}", headers={"Accept": "*/*", "Range": "bytes=0-9"}, expect=[200, 206, 404], observe={"headers": ["Content-Type"], "body": "none"})
    s.get("wfr-uri", "/files/uri/${mp_id}/${track_id}", accept="*/*", observe={"body": "text"}, expect=[200, 404])
    s.step("ingest", "POST", "/ingest/ingest/noop", form={"mediaPackage": "${mp}", "workflowInstanceId": "", "org.opencastproject.workflow.config.test": "1"}, expect=200, observe={"headers": ["Content-Type"], "body": "xml"},
           capture={"wf_id": {"xpath": ".", "attr": "id", "kind": "id"}})
    wait_event(s, "wait-processed", "${mp_id}")
    s.get("event", "/api/events/${mp_id}", query={"withmetadata": "true"})
    s.get("event-media", "/api/events/${mp_id}/media")
    s.get("admin-assets", "/admin-ng/event/${mp_id}/asset/assets.json")
    s.get("admin-event-metadata", "/admin-ng/event/${mp_id}/metadata.json")
    s.step("delete", "DELETE", "/api/events/${mp_id}", headers=JSON, expect=[200, 204], observe=obs(()))


def one_call():
    s = S("ingest", "ingest-add-mediapackage", "Single-call ingest (addMediaPackage and addMediaPackage/{workflow}) with multiple tracks read pairwise from flavor fields, with a series and metadata; ingest by URL.", ["ingest", "workflow", "upload"])
    s.uuid("ev1")
    s.uuid("ev2")
    from publish import encode_rules
    encode_rules(s)
    s.var("tag", "ocharness-ingest-onecall")
    s.fixture("clip", duration=3, size="160x120", rate=10, audio=True)
    s.step("series", "POST", "/api/series", headers=JSON, expect=201, capture={"series_id": {"json": "identifier", "kind": "id"}},
           multipart=[{"name": "metadata", "value": json.dumps([{"flavor": "dublincore/series", "fields": [{"id": "title", "value": "Ingest series ${tag}"}]}]), "content_type": "application/json"},
                      {"name": "acl", "value": json.dumps([{"allow": True, "role": "ROLE_ADMIN", "action": "read"}, {"allow": True, "role": "ROLE_ADMIN", "action": "write"}]), "content_type": "application/json"}])
    s.step("add-two-tracks", "POST", "/ingest/addMediaPackage/noop", expect=200, observe=obs(("Content-Type",)), capture={"wf1": {"xpath": ".", "attr": "id", "kind": "id"}},
           multipart=[part("flavor", "presenter/source"), part("flavor", "presentation/source"), part("title", "One call ${tag}"), part("creator", "Harness"), part("isPartOf", "${series_id}"),
                      part("identifier", "${ev1}"), part("license", "CC-BY"), part("description", "ingested in one call"),
                      file_part("presenter", fixture="clip", filename="a.mp4", content_type="video/mp4"), file_part("presentation", fixture="clip", filename="b.mp4", content_type="video/mp4")])
    wait_event(s, "wait-1", "${ev1}")
    s.get("event-1", "/api/events/${ev1}", query={"withmetadata": "true"})
    s.get("media-1", "/api/events/${ev1}/media")
    s.step("add-by-url", "POST", "/ingest/addMediaPackage/noop", expect=200, observe=obs(("Content-Type",)), capture={"wf2": {"xpath": ".", "attr": "id", "kind": "id"}},
           multipart=[part("flavor", "attachment/page"), part("mediaUri", "${base_url}/login.html"), part("title", "By URL ${tag}"), part("identifier", "${ev2}"), part("workflowInstanceId", "")])
    wait_event(s, "wait-2", "${ev2}")
    s.get("event-2", "/api/events/${ev2}")
    s.get("series-events", "/api/events", query={"filter": "is_part_of:${series_id}", "sort": "title:ASC"})
    s.step("delete-1", "DELETE", "/api/events/${ev1}", headers=JSON, expect=[200, 204], observe=obs(()))
    s.step("delete-2", "DELETE", "/api/events/${ev2}", headers=JSON, expect=[200, 204], observe=obs(()))
    s.step("series-delete", "DELETE", "/api/series/${series_id}", headers=JSON, expect=[200, 204], observe=obs(()))


def zipped():
    s = S("ingest", "ingest-zipped-mediapackage", "Zipped media package ingest (manifest.xml + media) with workflow selection; the package carries a fixed mediapackage id, so the event is read and removed again.", ["ingest", "workflow", "upload"])
    s.rule("archive-version-timing", "json-drop", "archive_version counts the snapshots taken so far; the noop workflow's last snapshot may or may not be done when processing_state turns SUCCEEDED.", paths=["archive_version"])
    zip_id = "a1b2c3d4-0000-4000-8000-00000000c0de"
    s.step("add-zip", "POST", "/ingest/addZippedMediaPackage/noop", multipart=[part("workflowInstanceId", ""), file_part("package", file=MEDIA + "package.zip", filename="package.zip", content_type="application/zip")],
           expect=[200, 201, 400, 500], observe={"headers": ["Content-Type"], "body": "none"})
    wait_event(s, "wait-processed", zip_id)
    s.get("event", "/api/events/" + zip_id, query={"withmetadata": "true"})
    s.get("event-media", "/api/events/" + zip_id + "/media")
    s.get("admin-assets", "/admin-ng/event/" + zip_id + "/asset/assets.json")
    s.step("delete", "DELETE", "/api/events/" + zip_id, headers=JSON, expect=[200, 202, 204], observe=obs(()))
    s.step("wait-deleted", "GET", "/api/events/" + zip_id, headers=JSON, expect=[200, 404], poll={"until": {"status": True, "equals": 404}, "timeout_s": 120, "interval_s": 2})


def errors():
    s = S("ingest", "ingest-errors-and-discard", "Ingest error responses and discarding a media package: invalid requests must keep their status codes and messages.", ["ingest", "errors"])
    s.fixture("clip", duration=2, size="160x120", rate=10, audio=False)
    s.step("create", "GET", "/ingest/createMediaPackage", headers={"Accept": "*/*"}, capture=MP, observe=XML)
    s.step("add-track-no-flavor", "POST", "/ingest/addTrack", multipart=[part("mediaPackage", "${mp}"), file_part("BODY", fixture="clip", filename="x.mp4", content_type="video/mp4")], expect=[400, 200, 500], observe=obs())
    s.step("add-track-bad-mp", "POST", "/ingest/addTrack", multipart=[part("mediaPackage", "not xml"), part("flavor", "presenter/source"), file_part("BODY", fixture="clip", filename="x.mp4", content_type="video/mp4")], expect=[400, 500], observe=obs(()))
    s.step("add-dc-bad", "POST", "/ingest/addDCCatalog", form={"mediaPackage": "${mp}", "dublinCore": "<broken"}, expect=[400, 500], observe=obs(()))
    s.step("add-attachment-no-body", "POST", "/ingest/addAttachment", form={"mediaPackage": "${mp}", "flavor": "attachment/x"}, expect=[400, 500, 412, 415], observe=obs(()))
    s.step("ingest-unknown-workflow", "POST", "/ingest/ingest/does-not-exist", form={"mediaPackage": "${mp}"}, expect=[200, 400, 404, 500], observe=obs(()), capture={"wf_unknown": {"xpath": ".", "attr": "id", "kind": "id", "optional": True}},
           desc="The pinned reference accepts an unknown workflow definition id and starts a workflow instance anyway (recorded as is).")
    s.step("ingest-empty", "POST", "/ingest/ingest", form={}, expect=[400, 500], observe=obs(()))
    s.step("add-mediapackage-no-media", "POST", "/ingest/addMediaPackage", multipart=[part("title", "x")], expect=[400, 500], observe=obs(()))
    s.step("discard", "POST", "/ingest/discardMediaPackage", form={"mediaPackage": "${mp}"}, expect=[200, 204], observe=obs(()))
    s.step("discard-multipart", "POST", "/ingest/discardMediaPackage", multipart=[part("mediaPackage", "${mp}")], expect=[200, 204, 400, 500], observe=obs(()))
    s.step("discard-bad", "POST", "/ingest/discardMediaPackage", form={"mediaPackage": "garbage"}, expect=[400, 500], observe=obs(()))
    s.step("schedule-no-dc", "POST", "/ingest/schedule", form={"mediaPackage": "${mp}"}, expect=[400, 500], observe=obs(()))


def studio_flow():
    """The upload sequence of Opencast Studio (studio/src/opencast.tsx): createMediaPackage, addDCCatalog (url-encoded DC in a multipart field), ACL as attachment, tracks, SMIL cutting catalog, ingest with studio-upload."""
    from urllib.parse import quote
    s = S("ingest", "ingest-studio-flow", "Exactly the request sequence of Opencast Studio (multipart form fields, url-encoded Dublin Core, ACL attachment, ending in the studio-upload workflow. (Studio's optional SMIL cutting catalog is not sent: with it the pinned reference's studio-upload fails in the cut operation, 'Unable to process SMIL: null'.)", ["ingest", "studio", "workflow", "browser-source"])
    from publish import encode_rules
    encode_rules(s)
    s.var("tag", "ocharness-studio")
    s.fixture("screen", duration=3, size="160x120", rate=10, audio=False)
    s.fixture("camera", duration=3, size="160x120", rate=10, audio=True)
    dcc = ('<?xml version="1.0" encoding="UTF-8"?>\n<dublincore xmlns="http://www.opencastproject.org/xsd/1.0/dublincore/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">\n'
           '    <dcterms:created xsi:type="dcterms:W3CDTF">2026-01-01T10:00:00Z</dcterms:created>\n    <dcterms:title>Studio ${tag}</dcterms:title>\n    <dcterms:creator>Studio Presenter</dcterms:creator>\n'
           '    <dcterms:temporal xsi:type="dcterms:Period">\n      start=2026-01-01T10:00:00Z; end=2026-01-01T10:00:03Z; scheme=W3CDTF;\n    </dcterms:temporal>\n    <dcterms:spatial>Opencast Studio</dcterms:spatial>\n</dublincore>\n')
    s.step("create", "GET", "/ingest/createMediaPackage", headers={"Accept": "*/*"}, capture={"mp": {"regex": "(?s)^(.*)$", "group": 1}}, observe=XML)
    s.step("dc-url-encoded", "POST", "/ingest/addDCCatalog", multipart=[part("mediaPackage", "${mp}"), part("dublinCore", quote(dcc, safe="")), part("flavor", "dublincore/episode")],
           expect=[200, 400], capture=None, observe={"headers": ["Content-Type"], "body": "text"},
           desc="Studio sends the Dublin Core url-encoded inside the multipart field (encodeURIComponent). The pinned reference answers 400 'Content is not allowed in prolog' (it does not decode): recorded as is, see corpus README.")
    s.step("dc", "POST", "/ingest/addDCCatalog", multipart=[part("mediaPackage", "${mp}"), part("dublinCore", dcc), part("flavor", "dublincore/episode")], expect=200, capture=MP, observe=XML)
    s.step("acl", "POST", "/ingest/addAttachment", multipart=[part("flavor", "security/xacml+episode"), part("mediaPackage", "${mp}"), file_part("BODY", file=MEDIA + "acl.xml", filename="acl.xml", content_type="text/xml")],
           expect=200, capture=MP, observe=XML)
    s.step("track-screen", "POST", "/ingest/addTrack", multipart=[part("flavor", "presentation/source"), part("mediaPackage", "${mp}"), file_part("BODY", fixture="screen", filename="screen.webm", content_type="video/webm")], expect=200, capture=MP, observe=XML)
    s.step("track-camera", "POST", "/ingest/addTrack", multipart=[part("flavor", "presenter/source"), part("mediaPackage", "${mp}"), file_part("BODY", fixture="camera", filename="camera.webm", content_type="video/webm")], expect=200, capture=MP,
           observe=XML)
    s.step("ingest", "POST", "/ingest/ingest", multipart=[part("mediaPackage", "${mp}"), part("workflowDefinitionId", "studio-upload")], expect=200, observe={"headers": ["Content-Type"], "body": "xml"},
           capture={"wf_id": {"xpath": ".", "attr": "id", "kind": "id"}, "event_id": {"xpath": "{http://mediapackage.opencastproject.org}mediapackage", "attr": "id", "kind": "id"}})
    wait_event(s, "wait-processed", "${event_id}", timeout=420)
    s.get("event", "/api/events/${event_id}", query={"withpublications": "true", "withmetadata": "true"})
    s.get("media", "/api/events/${event_id}/media")
    s.step("delete", "DELETE", "/api/events/${event_id}", headers=JSON, expect=[200, 202, 204], observe=obs(()))
    s.step("wait-deleted", "GET", "/api/events/${event_id}", headers=JSON, expect=[200, 404], poll={"until": {"status": True, "equals": 404}, "timeout_s": 240, "interval_s": 3})
