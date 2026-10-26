"""Area admin-ng (events): the event lifecycle through the Admin UI endpoints, including a real upload + publish-uploaded-assets workflow."""
import json
from lib import S, obs, JSON, part, jpart, regex_id, UUID_RX, EP_DC, MEDIA, file_part, wait_event

ID_NUM = ["**.current_acl"]


def admin_new_event_payload(title, extra_meta=(), source=None, workflow="publish-uploaded-assets", access=None, options=True):
    fields = [{"id": "title", "value": title, "type": "text"}, {"id": "description", "value": "created by the harness", "type": "text_long"}] + list(extra_meta)
    return {"metadata": [dict(EP_DC, fields=fields)],
            "processing": {"workflow": workflow, "configuration": {}},
            "access": access or {"acl": {"ace": [{"action": "read", "allow": True, "role": "ROLE_ADMIN"}, {"action": "write", "allow": True, "role": "ROLE_ADMIN"}]}},
            "source": source or {"type": "UPLOAD"},
            "assets": {"workflow": "publish-uploaded-assets", "options": [
                {"id": "track_presenter", "type": "track", "flavorType": "presenter", "flavorSubType": "source", "multiple": False, "displayOrder": 1, "accept": ".mp4"}] if options else []}}


def build():
    lifecycle()
    bulk()


def lifecycle():
    s = S("admin-ng", "adminng-event-lifecycle", "Admin UI event flow on a real upload: create with a presenter track and the publish-uploaded-assets workflow, wait, read every detail tab "
          "(metadata, assets, publications, workflows, operations, comments, access, scheduling), comment thread, metadata/access update, add assets, delete. "
          "Request shapes from the Admin UI source (eventSlice.ts, eventDetailsSlice.ts).", ["admin-ui", "workflow", "crud", "upload"])
    s.uuid("unused") if False else None
    s.var("tag", "ocharness-event-admin")
    s.fixture("clip", duration=5, size="320x240", rate=25, audio=True)
    s.rule("operation-ids", "json-epoch", "Workflow operation ids are database sequence values; strings (media/catalog ids) are not touched.", paths=["[*].id"])
    s.rule("current-acl-id", "json-drop", "access.json reports the numeric id of the managed ACL that matches the event's ACL (database sequence).", paths=ID_NUM)
    payload = admin_new_event_payload("Admin event ${tag}", extra_meta=[{"id": "subject", "value": "harness", "type": "text"}])
    s.step("create", "POST", "/admin-ng/event/new", multipart=[part("metadata", json.dumps(payload)), file_part("track_presenter.0", fixture="clip", filename="clip.mp4", content_type="video/mp4")],
           expect=201, observe={"headers": ["Content-Type"], "body": "none"}, capture={"event_id": regex_id(UUID_RX, body_source=True) if False else regex_id(UUID_RX)})
    wait_event(s, "wait-processed", "${event_id}")
    e = "/admin-ng/event/${event_id}"
    s.get("event", e)
    s.get("metadata", e + "/metadata.json")
    s.get("access", e + "/access.json")
    s.get("assets", e + "/asset/assets.json")
    s.step("media-list", "GET", e + "/asset/media/media.json", headers=JSON, observe=obs(), capture={"media_id": {"json": "[0].id", "kind": "id"}})
    s.get("media-one", e + "/asset/media/${media_id}.json")
    s.step("catalog-list", "GET", e + "/asset/catalog/catalogs.json", headers=JSON, observe=obs(), capture={"catalog_id": {"json": "[0].id", "kind": "id"}})
    s.get("catalog-one", e + "/asset/catalog/${catalog_id}.json")
    s.step("attachment-list", "GET", e + "/asset/attachment/attachments.json", headers=JSON, observe=obs(), capture={"attachment_id": {"json": "[0].id", "kind": "id"}})
    s.get("attachment-one", e + "/asset/attachment/${attachment_id}.json")
    s.get("publication-list", e + "/asset/publication/publications.json")
    s.get("publications", e + "/publications.json")
    s.get("publication-unknown", e + "/asset/publication/nope.json", expect=[404, 200], observe=obs(()))
    s.get("has-transaction", e + "/hasActiveTransaction", accept="*/*")
    s.get("tobira-pages", e + "/tobira/pages", expect=[200, 503], observe=obs(()))
    s.get("scheduling-none", e + "/scheduling.json", expect=[404, 200], observe=obs(()))
    s.step("workflows", "GET", e + "/workflows.json", headers=JSON, observe=obs(), capture={"workflow_id": {"json": "results[0].id", "kind": "id"}})
    s.get("workflow-one", e + "/workflows/${workflow_id}.json")
    s.get("workflow-operations", e + "/workflows/${workflow_id}/operations.json")
    s.get("workflow-operation", e + "/workflows/${workflow_id}/operations/1", expect=[200, 404])
    s.get("workflow-errors", e + "/workflows/${workflow_id}/errors.json")
    # comments
    s.step("comment-create", "POST", e + "/comment", form={"text": "First comment", "reason": "EVENTS.EVENTS.DETAILS.COMMENTS.REASONS.OTHER"}, expect=[200, 201], observe=obs(),
           capture={"comment_id": {"json": "id", "kind": "id", "optional": True}})
    s.get("comments", e + "/comments")
    s.get("comment-one", e + "/comment/${comment_id}")
    s.step("comment-update", "PUT", e + "/comment/${comment_id}", form={"text": "First comment, edited", "reason": "EVENTS.EVENTS.DETAILS.COMMENTS.REASONS.OTHER"}, expect=[200, 204], observe=obs())
    s.step("comment-reply", "POST", e + "/comment/${comment_id}/reply", form={"text": "A reply", "resolved": "false"}, expect=[200, 201], observe=obs(),
           capture={"reply_id": {"json": "replies[0].id", "kind": "id", "optional": True}})
    s.step("reply-update", "PUT", e + "/comment/${comment_id}/${reply_id}", form={"text": "A reply, edited"}, expect=[200, 204, 404], observe=obs())
    s.get("comments-after-reply", e + "/comments")
    s.step("comment-resolve", "POST", e + "/comment/${comment_id}", expect=[200, 204], observe=obs())
    s.step("reply-delete", "DELETE", e + "/comment/${comment_id}/${reply_id}", expect=[200, 204, 404], observe=obs())
    s.step("comment-delete", "DELETE", e + "/comment/${comment_id}", expect=[200, 204], observe=obs())
    s.get("comments-final", e + "/comments")
    # updates
    s.step("metadata-update", "PUT", e + "/metadata", form={"metadata": json.dumps([dict(EP_DC, fields=[{"id": "title", "value": "Admin event ${tag} edited"}, {"id": "language", "value": "deu"}])])}, expect=[200, 204], observe=obs())
    s.get("metadata-after", e + "/metadata.json")
    acl = {"acl": {"ace": [{"action": "read", "allow": True, "role": "ROLE_ADMIN"}, {"action": "write", "allow": True, "role": "ROLE_ADMIN"}, {"action": "read", "allow": True, "role": "ROLE_USER_HARNESS"}]}}
    s.step("access-update", "POST", e + "/access", form={"acl": json.dumps(acl)}, expect=[200, 204], observe=obs())
    s.get("access-after", e + "/access.json")
    opt = {"id": "track_subtitles", "type": "track", "flavorType": "captions", "flavorSubType": "source", "tags": "generator:unknown", "displayOrder": 3, "accept": ".vtt"}
    s.step("add-asset", "POST", e + "/assets", multipart=[part("metadata", json.dumps({"assets": {"workflow": "publish-uploaded-assets", "options": [opt]},
           "processing": {"workflow": "publish-uploaded-assets", "configuration": {"downloadSourceflavorsExist": "true", "download-source-flavors": "captions/source"}}})),
           file_part("track_subtitles.0", file=MEDIA + "captions.vtt", filename="captions.vtt", content_type="text/vtt")], expect=[200, 201, 204], observe=obs())
    wait_event(s, "wait-asset-workflow", "${event_id}")
    s.get("assets-after", e + "/asset/assets.json")
    s.get("event-list-by-id", "/admin-ng/event/events.json", query={"filter": "textFilter:${tag}", "sort": "title:ASC", "limit": "10", "offset": "0"})
    s.get("event-list-status", "/admin-ng/event/events.json", query={"filter": "textFilter:${tag},status:EVENTS.EVENTS.STATUS.PROCESSED"})
    s.get("event-list-source", "/admin-ng/event/events.json", query={"filter": "textFilter:${tag},source:ARCHIVE"})
    s.get("event-list-series-none", "/admin-ng/event/events.json", query={"filter": "textFilter:${tag},series:nothing"}, expect=[200, 400])
    s.get("event-list-date", "/admin-ng/event/events.json", query={"filter": "textFilter:${tag},startDate:2020-01-01T00:00:00.000Z/2099-01-01T00:00:00.000Z"})
    s.get("event-list-bad-filter", "/admin-ng/event/events.json", query={"filter": "bogus:1", "limit": "1"}, expect=[200, 400, 500], observe={"body": "none"})
    s.step("events-metadata", "POST", "/admin-ng/event/events/metadata.json", form={"eventIds": json.dumps(["${event_id}"])}, expect=[200, 400, 415], observe=obs(()))
    s.step("workflow-properties", "POST", "/admin-ng/event/workflowProperties", form={"eventIds": json.dumps(["${event_id}"])}, expect=[200, 400, 415], observe=obs(()))
    s.get("catalog-adapters", "/admin-ng/event/catalogAdapters")
    s.step("delete", "DELETE", e, expect=[200, 204], observe={"body": "none"})
    s.get("event-after-delete", e, expect=[404, 200, 500], observe=obs(()))
    s.step("delete-again", "DELETE", e, expect=[404, 200, 204, 500], observe=obs(()))


def bulk():
    s = S("admin-ng", "adminng-event-bulk", "Bulk operations of the events table: create several events by upload, bulk metadata read/update, conflicts check, scheduling info, multi delete.", ["admin-ui", "upload", "bulk"])
    s.rule("bulk-id-sets", "json-sort", "The lists of merged / unknown / running event ids are sets (hash order of random ids).", paths=["merged", "notFound", "runningWorkflow"])
    s.var("tag", "ocharness-event-bulk")
    s.fixture("clip", duration=2, size="160x120", rate=10, audio=False)
    ids = []
    for i in (1, 2):
        payload = admin_new_event_payload("Bulk %d ${tag}" % i, options=True)
        s.step("create-%d" % i, "POST", "/admin-ng/event/new", multipart=[part("metadata", json.dumps(payload)), file_part("track_presenter.0", fixture="clip", filename="c.mp4", content_type="video/mp4")],
               expect=201, observe={"body": "none"}, capture={"event_%d" % i: regex_id(UUID_RX)})
        ids.append("${event_%d}" % i)
    for i in (1, 2):
        wait_event(s, "wait-%d" % i, "${event_%d}" % i)
    s.get("list", "/admin-ng/event/events.json", query={"filter": "textFilter:${tag}", "sort": "title:ASC"})
    s.step("bulk-metadata", "POST", "/admin-ng/event/events/metadata.json", form={"eventIds": json.dumps(ids)}, expect=[200, 400], observe=obs(()))
    s.step("bulk-update-metadata", "PUT", "/admin-ng/event/events/metadata", form={"eventIds": json.dumps(ids), "metadata": json.dumps([dict(EP_DC, fields=[{"id": "description", "value": "bulk changed", "type": "text_long"}])])},
           expect=[200, 204, 400], observe=obs(()))
    s.step("bulk-conflicts", "POST", "/admin-ng/event/bulk/conflicts", multipart=[part("update", json.dumps([{"events": [ids[0]], "scheduling": {"timezone": "UTC", "start": {"hour": 10, "minute": 0}, "end": {"hour": 11, "minute": 0}, "weekday": "MO", "agentId": "nope"}}]))],
           expect=[200, 204, 400, 404, 409, 500], observe={"body": "none"})
    s.step("bulk-update", "PUT", "/admin-ng/event/bulk/update", multipart=[part("update", json.dumps([{"events": [ids[0]], "metadata": dict(EP_DC, fields=[{"id": "title", "label": "EVENTS.EVENTS.DETAILS.METADATA.TITLE", "readOnly": False, "required": False, "type": "text", "value": "Bulk 1 renamed ${tag}"}])}]))],
           expect=[200, 204, 400, 404, 409, 500], observe=obs(()))
    s.step("scheduling-info", "POST", "/admin-ng/event/scheduling.json", multipart=[part("eventIds", ids[0]), part("eventIds", ids[1]), part("ignoreNonScheduled", "true")], expect=[200, 400], observe=obs(()))
    s.step("delete-multi", "POST", "/admin-ng/event/deleteEvents", json=ids, expect=[200, 204], observe=obs(()))
    s.get("list-after", "/admin-ng/event/events.json", query={"filter": "textFilter:${tag}"})
