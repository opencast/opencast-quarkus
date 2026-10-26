"""Areas workflow + search: a full schedule-and-upload run with publication to the player, OAI-PMH and the External API, then search / player / OAI-PMH / signing reads,
republish metadata, retract. Also the failing-workflow path. DEV_EVENT=<id> skips creation (development aid, never used for recording)."""
import json
import os
from lib import S, obs, JSON, part, jpart, regex_id, UUID_RX, API_ACL, file_part, wait_event

DEV = os.environ.get("DEV_EVENT")
MEDIA_NOISE = ["**.size", "**.checksum", "**.bitrate", "**.audio.bitrate", "**.video.bitrate", "**.framecount"]


def encode_rules(s):
    s.rule("workflow-operation-ids", "json-epoch", "Numeric operation instance ids of a workflow (database sequence); string ids are not touched.", paths=["operations[*].identifier", "[*].id"])
    s.rule("encoded-media-noise", "json-drop", "Sizes, checksums and bit rates of encoded media depend on the encoder build and version, not on the contract (ADR-0009: media output is not byte-identical). Durations, frame rate, dimensions and stream presence are kept.", paths=MEDIA_NOISE)
    s.rule("sort-event-sets", "json-sort", "Sets in event JSON.", paths=["publication_status", "contributor", "presenter", "subjects"])
    s.rule("sort-publication-lists", "json-sort", "Media, attachments and catalogs of a publication are sets; the reference returns them in the order of random element ids. Sorted by flavor / type and url (generated ids are masked in the sort key).",
           paths=["media", "attachments", "catalogs", "metadata", "**.media", "**.attachments", "**.catalogs", "**.metadata"], by=["flavor", "url", "width", "height"])
    s.rule("sort-searchable-acl", "json-sort", "The searchable ACL of a series in the search service is a set.", paths=["**.searchable_acl.read", "**.searchable_acl.write"])
    s.rule("sort-mediapackage-elements", "json-sort", "Tracks / attachments / catalogs inside mediapackage JSON of the search service are sets.", paths=["**.track", "**.attachment", "**.catalog"], by=["type", "url", "video.resolution"])
    s.rule("sort-media-lists", "json-sort", "Top-level media lists of the External API (GET /api/events/{id}/media) are sets (random element id order). Other top-level arrays have no flavor / uri and keep their order.", paths=["$"], by=["flavor", "uri"])
    s.rule("sort-editor-tracks", "json-sort", "The editor's track list is a set.", paths=["tracks"], by=["flavor.type", "flavor.subtype", "uri"])
    s.rule("sort-acl-entries", "json-sort", "ACL entries are a set.", paths=["acl", "**.acl"], by=["role", "action"])


def build():
    publish_flow()


def publish_flow():
    s = S("workflow", "workflow-publish-engage-oaipmh", "Full schedule-and-upload run on an uploaded presenter+presentation pair: encode, thumbnails, segmentation, publish to the player (Engage) and the internal channel; "
          "then every read the clients do on the result (External API publications, search service, player redirect and pages, published files incl. range requests, URL signing), "
          "republish metadata, retract and delete. The most expensive scenario (about 5 minutes on the reference).", ["workflow", "publish", "search", "player", "upload", "heavy"])
    encode_rules(s)
    s.var("tag", "ocharness-publish")
    s.fixture("presenter", duration=6, size="320x240", rate=25, audio=True)
    s.fixture("presentation", duration=6, size="320x240", rate=5, audio=False)
    if DEV:
        s.var("event_id", DEV)
        s.d["vars"]["event_id"] = {"value": DEV, "id": True}
    else:
        s.step("series", "POST", "/api/series", headers=JSON, expect=201, capture={"series_id": {"json": "identifier", "kind": "id"}},
               multipart=[jpart("metadata", [{"flavor": "dublincore/series", "fields": [{"id": "title", "value": "Published series ${tag}"}, {"id": "creator", "value": ["Series Owner"]}]}]),
                          jpart("acl", API_ACL + [{"allow": True, "role": "ROLE_ANONYMOUS", "action": "read"}])])
        s.step("create", "POST", "/api/events", headers=JSON, expect=201, observe=obs(("Content-Type",)), capture={"event_id": {"json": "identifier", "kind": "id"}},
               multipart=[jpart("metadata", [{"flavor": "dublincore/episode", "fields": [{"id": "title", "value": "Published event ${tag}"}, {"id": "isPartOf", "value": "${series_id}"},
                                                                                      {"id": "creator", "value": ["Presenter One"]}, {"id": "description", "value": "published by the harness"}, {"id": "subject", "value": ["harness"]}]}]),
                          jpart("acl", API_ACL + [{"allow": True, "role": "ROLE_ANONYMOUS", "action": "read"}]),
                          jpart("processing", {"workflow": "schedule-and-upload", "configuration": {"flagForCutting": "false", "flagForReview": "false", "publishToEngage": "true", "publishToOaiPmh": "true",
                                                                                                    "publishToApi": "true", "straightToPublishing": "true", "comment": "harness"}}),
                          file_part("presenter", fixture="presenter", filename="presenter.mp4", content_type="video/mp4"),
                          file_part("presentation", fixture="presentation", filename="presentation.mp4", content_type="video/mp4")])
        wait_event(s, "wait-published", "${event_id}", timeout=900)
    e = "/api/events/${event_id}"
    s.get("event", e, query={"withpublications": "true", "withmetadata": "true"})
    s.get("event-signed", e, query={"sign": "true", "withpublications": "true"}, observe={"headers": ["Content-Type"], "body": "none"})
    s.get("publications", e + "/publications")
    s.step("publication-ids", "GET", e + "/publications", headers=JSON, capture={"publication_id": {"json": "[0].id", "kind": "id"}}, observe=None)
    s.get("publication-one", e + "/publications/${publication_id}")
    s.get("media", e + "/media")
    s.get("list-published", "/api/events", query={"filter": "textFilter:${tag},status:EVENTS.EVENTS.STATUS.PROCESSED", "withpublications": "true"})
    # admin ui views
    s.get("admin-event", "/admin-ng/event/${event_id}")
    s.get("admin-publications", "/admin-ng/event/${event_id}/publications.json")
    s.get("admin-assets", "/admin-ng/event/${event_id}/asset/assets.json")
    s.get("admin-asset-publications", "/admin-ng/event/${event_id}/asset/publication/publications.json")
    s.step("admin-publication-id", "GET", "/admin-ng/event/${event_id}/asset/publication/publications.json", headers=JSON, capture={"admin_publication_id": {"json": "[0].id", "kind": "id"}}, observe=None)
    s.get("admin-asset-publication", "/admin-ng/event/${event_id}/asset/publication/${admin_publication_id}.json")
    s.step("workflows", "GET", "/admin-ng/event/${event_id}/workflows.json", headers=JSON, observe=obs(), capture={"workflow_id": {"json": "results[0].id", "kind": "id"}})
    s.get("workflow-operations", "/admin-ng/event/${event_id}/workflows/${workflow_id}/operations.json")
    s.get("workflow-detail", "/admin-ng/event/${event_id}/workflows/${workflow_id}.json")
    s.get("admin-list-published", "/admin-ng/event/events.json", query={"filter": "textFilter:${tag}"})
    # search service
    s.get("search-episode-id", "/search/episode.json", query={"id": "${event_id}"})
    s.get("search-episode-q", "/search/episode.json", query={"q": "${tag}", "limit": "5", "offset": "0"})
    s.get("search-episode-series", "/search/episode.json", query={"sid": "${series_id}"}) if not DEV else None
    s.get("search-episode-none", "/search/episode.json", query={"id": "00000000-0000-0000-0000-000000000000"})
    s.get("search-episode-sort", "/search/episode.json", query={"q": "${tag}", "sort": "created desc"})
    s.get("search-episode-bad-sort", "/search/episode.json", query={"q": "${tag}", "sort": "nonsense"}, expect=400, observe=obs(()))
    s.get("search-episode-sign", "/search/episode.json", query={"id": "${event_id}", "sign": "true"}, observe={"headers": ["Content-Type"], "body": "none"})
    s.get("search-episode-live", "/search/episode.json", query={"id": "${event_id}", "live": "false", "sname": "x"})
    s.get("search-series", "/search/series.json", query={"q": "${tag}", "sort": "title asc", "limit": "5"})
    s.get("search-series-bad-sort", "/search/series.json", query={"sort": "nonsense"}, expect=400, observe=obs(()))
    s.get("search-series-id", "/search/series.json", query={"id": "${series_id}"}) if not DEV else None
    s.get("search-episode-xml", "/search/episode.xml", query={"id": "${event_id}"}, accept="*/*", expect=[200, 404, 406], observe={"headers": ["Content-Type"], "body": "xml"})
    # player / published files
    s.step("play-redirect", "GET", "/play/${event_id}", headers={"Accept": "text/html"}, expect=[301, 302, 307], observe={"headers": ["Location"], "body": "none"})
    s.get("player-watch", "/paella8/ui/watch.html", query={"id": "${event_id}"}, accept="text/html", observe={"headers": ["Content-Type"], "body": "none"})
    s.get("engage-watch", "/engage/ui/watch.html", query={"id": "${event_id}"}, accept="text/html", observe={"headers": ["Content-Type"], "body": "none"})
    s.step("media-path", "GET", e + "/publications", headers=JSON, observe=None, capture={"media_path": {"regex": "\"url\":\"https?://[^/\"]+(/static/[^\"]+\\.mp4)\"", "group": 1}})
    s.step("image-path", "GET", e + "/publications", headers=JSON, observe=None, capture={"image_path": {"regex": "\"url\":\"https?://[^/\"]+(/static/[^\"]+player\\.jpg)\"", "group": 1}})
    s.step("media-get", "GET", "${media_path}", headers={"Accept": "*/*"}, observe={"headers": ["Content-Type", "Accept-Ranges"], "body": "none"})
    s.step("media-range", "GET", "${media_path}", headers={"Accept": "*/*", "Range": "bytes=0-99"}, expect=[200, 206], observe={"headers": ["Content-Type"], "body": "none"})
    s.step("media-head", "HEAD", "${media_path}", expect=[200], observe={"headers": ["Content-Type"], "body": "none"})
    s.step("image-get", "GET", "${image_path}", headers={"Accept": "*/*"}, observe={"headers": ["Content-Type"], "body": "none"})
    s.get("static-missing", "/static/mh_default_org/engage-player/${event_id}/nope/nothing.mp4", expect=404, observe=obs(()), accept="*/*")
    # editor service (the Opencast editor reads the event, locks it, saves)
    s.get("editor-edit", "/editor/${event_id}/edit.json", accept="*/*", expect=[200, 404, 500], observe=obs(), )
    s.get("editor-metadata", "/editor/${event_id}/metadata.json", accept="*/*", expect=[200, 404, 500], observe=obs())
    s.uuid("lock_uuid") if False else None
    s.step("editor-lock", "POST", "/editor/${event_id}/lock", form={"user": "admin", "uuid": "11111111-2222-4333-8444-555555555555"}, expect=[200, 201, 204, 400, 409, 500], observe=obs())
    s.step("editor-unlock", "DELETE", "/editor/${event_id}/lock/11111111-2222-4333-8444-555555555555", expect=[200, 204, 404, 409, 500], observe={"body": "none"})
    s.step("editor-save-invalid", "POST", "/editor/${event_id}/edit.json", json={"segments": [], "tracks": [], "workflows": "does-not-exist", "metadataJSON": "[]"}, expect=[200, 204, 400, 404, 500], observe={"body": "none"})
    s.get("asset-url", "/api/events/${event_id}/media", observe=None) if False else None
    s.step("asset-path", "GET", e + "/media", headers=JSON, observe=None, capture={"asset_path": {"regex": "\"uri\":\"https?://[^/\"]+(/assets/assets/[^\"]+)\"", "group": 1}})
    s.step("asset-get", "GET", "${asset_path}", headers={"Accept": "*/*"}, expect=[200, 404], observe={"headers": ["Content-Type"], "body": "none"})
    # what the player requests besides the media
    s.get("player-config", "/ui/config/paella8/config.json", accept="*/*", observe={"headers": ["Content-Type"], "body": "none"})
    s.get("player-custom-theme", "/ui/config/paella8/custom_theme/theme.json", accept="*/*", expect=404, observe=obs(()))
    s.get("player-episode-one", "/search/episode.json", query={"id": "${event_id}", "limit": "1"})
    # signing
    s.get("signing-accepts", "/signing/accepts", query={"baseUrl": "${base_url}/static/mh_default_org/engage-player/x.mp4"}, accept="*/*", expect=[200, 400, 500], observe={"body": "text"})
    s.step("api-sign", "POST", "/api/security/sign", headers=JSON, form={"url": "${base_url}${media_path}"}, expect=[200, 400, 500], observe={"headers": ["Content-Type"], "body": "none"})
    if not DEV:
        # republish metadata and retract
        s.step("republish", "POST", "/api/workflows", headers=JSON, form={"event_identifier": "${event_id}", "workflow_definition_identifier": "republish-metadata", "configuration": "{}"}, expect=[201, 200], observe=obs(), capture={"republish_id": {"json": "identifier", "kind": "id"}})
        s.step("wait-republish", "GET", "/api/workflows/${republish_id}", headers=JSON, poll={"until": {"json": "state", "in": ["succeeded", "failed", "stopped"]}, "timeout_s": 300, "interval_s": 3})
        s.get("republish-result", "/api/workflows/${republish_id}", query={"withoperations": "true"})
        s.step("retract", "POST", "/api/workflows", headers=JSON, form={"event_identifier": "${event_id}", "workflow_definition_identifier": "retract", "configuration": "{}"}, expect=[201, 200], observe=obs(), capture={"retract_id": {"json": "identifier", "kind": "id"}})
        s.step("wait-retract", "GET", "/api/workflows/${retract_id}", headers=JSON, poll={"until": {"json": "state", "in": ["succeeded", "failed", "stopped"]}, "timeout_s": 300, "interval_s": 3})
        s.get("after-retract-publications", e + "/publications")
        s.get("after-retract-search", "/search/episode.json", query={"id": "${event_id}"})
        s.step("delete", "DELETE", e, headers=JSON, expect=[200, 202, 204], observe=obs(()))
        s.step("wait-deleted", "GET", e, headers=JSON, expect=[200, 404], poll={"until": {"status": True, "equals": 404}, "timeout_s": 300, "interval_s": 3}, desc="Deleting a published event is asynchronous (202): wait until it is gone.")
    if not DEV:
        s.step("series-delete", "DELETE", "/api/series/${series_id}", headers=JSON, expect=[200, 204], observe=obs(()))
