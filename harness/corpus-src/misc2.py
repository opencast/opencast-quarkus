"""Area misc (wave 2): playlist service + External API writes, service registry maintenance, Tobira series paths, statistics export."""
import json
from lib import S, obs, JSON, part, jpart, regex_id, UUID_RX, API_ACL


def build():
    playlists()
    registry()


def playlists():
    s = S("misc", "playlists-service-and-api", "Playlist service REST (new.json/new.xml, update, entries, delete) and External API playlists (create, update, delete) with events as entries.", ["playlists", "crud", "external-api"])
    s.rule("playlist-updated-ms", "json-epoch", "Playlist 'updated' is the wall-clock time of the last change (epoch milliseconds).", paths=["**.updated"])
    s.rule("playlist-updated-xml", "regex", "Same value inside the XML representation.", pattern="(?<=>)1[0-9]{12}(?=<)", replace="<epoch-ms>", fields=["$xml"])
    s.rule("playlist-ace-ids", "json-drop", "Database ids of the playlist's access control entries and entries (sequence values).", paths=["**.accessControlEntries[*].id", "**.entries[*].id", "accessControlEntries[*].id", "entries[*].id", "**.entries.id"])
    s.var("tag", "ocharness-playlist")
    s.step("event", "POST", "/api/events", headers=JSON, expect=201, capture={"event_id": {"json": "identifier", "kind": "id"}},
           multipart=[jpart("metadata", [{"flavor": "dublincore/episode", "fields": [{"id": "title", "value": "Playlist entry ${tag}"}]}]), jpart("acl", API_ACL), jpart("processing", {"workflow": "noop", "configuration": {}})])
    s.step("wait-event", "GET", "/api/events/${event_id}", headers=JSON, poll={"until": {"json": "processing_state", "equals": "SUCCEEDED"}, "timeout_s": 120, "interval_s": 2}, observe=None)
    pl = {"title": "Service playlist ${tag}", "description": "d", "creator": "Harness", "entries": [{"contentId": "${event_id}", "type": "EVENT"}],
          "accessControlEntries": [{"allow": True, "role": "ROLE_ADMIN", "action": "read"}, {"allow": True, "role": "ROLE_ADMIN", "action": "write"}]}
    s.step("new-json", "POST", "/playlists/new.json", form={"playlist": json.dumps(pl)}, expect=[200, 201], observe=obs(), capture={"playlist_id": {"json": "playlist.id", "kind": "id", "optional": True}})
    s.step("new-xml", "POST", "/playlists/new.xml", form={"playlist": json.dumps(dict(pl, title="Service playlist xml ${tag}"))}, expect=[200, 201, 400, 500], headers={"Accept": "*/*"}, observe={"headers": ["Content-Type"], "body": "xml"})
    s.get("list", "/playlists/playlists.json", query={"limit": "10"}, observe={"headers": ["Content-Type"], "body": "none"})
    s.get("get", "/playlists/${playlist_id}.json", expect=[200, 404])
    s.step("update-json", "PUT", "/playlists/${playlist_id}.json", form={"playlist": json.dumps(dict(pl, description="changed"))}, expect=[200, 204, 400, 404, 500], observe=obs())
    s.step("update-xml", "PUT", "/playlists/${playlist_id}.xml", form={"playlist": json.dumps(dict(pl, description="changed again"))}, headers={"Accept": "*/*"}, expect=[200, 204, 400, 404, 500], observe={"headers": ["Content-Type"], "body": "auto"})
    s.step("entry-new", "POST", "/playlists/${playlist_id}/entries/new", form={"contentId": "${event_id}", "type": "EVENT"}, expect=[200, 201, 400, 404, 405, 500], observe=obs())
    s.step("entry-update", "POST", "/playlists/${playlist_id}/entries/1", form={"contentId": "${event_id}", "type": "EVENT"}, expect=[200, 204, 400, 404, 405, 500], observe=obs())
    s.get("get-after", "/playlists/${playlist_id}.json", expect=[200, 404])
    s.step("delete", "DELETE", "/playlists/${playlist_id}", expect=[200, 204, 404], observe=obs())
    s.get("get-after-delete", "/playlists/${playlist_id}.json", expect=404, observe=obs(()))
    s.step("api-create", "POST", "/api/playlists", headers=JSON, form={"playlist": json.dumps(dict(pl, title="API playlist ${tag}"))}, expect=[200, 201, 400], observe=obs(), capture={"api_playlist_id": {"json": "id", "kind": "id", "optional": True}})
    s.get("api-get", "/api/playlists/${api_playlist_id}", expect=[200, 404])
    s.step("api-update", "PUT", "/api/playlists/${api_playlist_id}", headers=JSON, form={"playlist": json.dumps(dict(pl, title="API playlist ${tag} v2"))}, expect=[200, 400, 404], observe=obs())
    s.get("api-list", "/api/playlists", query={"limit": "50", "sort": "updated:DESC"}, observe={"headers": ["Content-Type"], "body": "none"}, expect=[200, 400])
    s.step("api-delete", "DELETE", "/api/playlists/${api_playlist_id}", headers=JSON, expect=[200, 204, 404], observe=obs())
    s.step("api-delete-again", "DELETE", "/api/playlists/${api_playlist_id}", headers=JSON, expect=[404], observe=obs(()))
    s.step("event-delete", "DELETE", "/api/events/${event_id}", headers=JSON, expect=[200, 204], observe=obs(()))


def registry():
    s = S("misc", "serviceregistry-and-tobira-admin", "Service registry maintenance toggle and sanitize (Admin UI services page), Tobira series path endpoints (503 when Tobira is not configured) and statistics export.", ["serviceregistry", "admin-ui"])
    s.step("maintenance-on", "POST", "/services/maintenance", form={"host": "${base_url}", "maintenance": "true"}, expect=[200, 204, 400, 404, 500], observe={"body": "none"})
    s.step("maintenance-off", "POST", "/services/maintenance", form={"host": "${base_url}", "maintenance": "false"}, expect=[200, 204, 400, 404, 500], observe={"body": "none"})
    s.step("maintenance-unknown-host", "POST", "/services/maintenance", form={"host": "http://no-such-host:1", "maintenance": "true"}, expect=[200, 204, 400, 404, 500], observe=obs(()))
    s.step("sanitize-unknown", "POST", "/services/sanitize", form={"serviceType": "org.opencastproject.nothing", "host": "http://no-such-host:1"}, expect=[200, 204, 400, 404, 500], observe=obs(()))
    s.get("available-xml", "/services/available.xml", query={"serviceType": "org.opencastproject.ingest"}, accept="*/*", expect=[200, 204, 404, 400], observe={"headers": ["Content-Type"], "body": "xml"})
    s.get("available-json", "/services/available.json", query={"serviceType": "org.opencastproject.nothing"}, accept="*/*", expect=[200, 204, 404, 400], observe={"headers": ["Content-Type"], "body": "none"})
    s.step("tobira-path-add", "POST", "/admin-ng/series/does-not-exist/tobira/path", form={"pathComponents": json.dumps([])}, expect=[400, 404, 500, 503], observe=obs(()))
    s.step("tobira-path-delete", "DELETE", "/admin-ng/series/does-not-exist/tobira/%2Fx", expect=[400, 404, 500, 503], observe=obs(()))
    s.get("statistics-export", "/admin-ng/statistics/export.csv", query={"dataResolution": "monthly", "from": "2020-01-01", "to": "2020-12-31", "providerId": "nothing", "resourceId": "nothing", "dataFormat": "csv"},
          accept="*/*", expect=[200, 400, 404, 500], observe={"body": "none"})
    s.step("statistics-data", "POST", "/admin-ng/statistics/data.json", form={"data": json.dumps([{"providerId": "nothing", "from": "2020-01-01", "to": "2020-12-31", "dataResolution": "monthly", "resourceId": "x"}])}, expect=[200, 400, 404, 500], observe=obs(()))
    s.get("statistics-providers-organization", "/admin-ng/statistics/providers.json", query={"resourceType": "organization"})
    s.get("statistics-providers-series", "/admin-ng/statistics/providers.json", query={"resourceType": "series"})
