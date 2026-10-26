"""Area misc: static files service, working file repository, URL signing, Tobira, studio API, redirect, LTI and the other small external endpoints."""
import json
from lib import S, obs, JSON, part, jpart, file_part, MEDIA, regex_id, UUID_RX, API_ACL


def build():
    staticfiles()
    small_services()


def staticfiles():
    s = S("misc", "staticfiles-and-themes", "Static file service (upload, persist, url, get, delete) used by the theme editor, and a theme referencing the persisted file.", ["staticfiles", "themes", "upload"])
    s.d["vars"]["tname"] = {"gen": "hex8", "id": True}
    s.step("upload", "POST", "/staticfiles", multipart=[file_part("BODY", file=MEDIA + "title.png", filename="title.png", content_type="image/png")], expect=201, observe={"headers": ["Content-Type"], "body": "text"},
           capture={"file_id": regex_id(UUID_RX)})
    s.get("url", "/staticfiles/${file_id}/url", accept="*/*", observe={"headers": ["Content-Type"], "body": "text"})
    s.get("get-before-persist", "/staticfiles/${file_id}", accept="*/*", expect=[200, 404], observe={"headers": ["Content-Type"], "body": "none"})
    s.step("persist", "POST", "/staticfiles/${file_id}/persist", expect=[200, 204], observe={"body": "none"})
    s.get("get", "/staticfiles/${file_id}", accept="*/*", expect=[200, 404], observe={"headers": ["Content-Type"], "body": "none"})
    s.step("theme", "POST", "/admin-ng/themes", form={"name": "static-${tname}", "description": "with watermark", "bumperActive": "false", "trailerActive": "false", "titleSlideActive": "false", "licenseSlideActive": "false",
                                                      "watermarkActive": "true", "watermarkFile": "${file_id}", "watermarkPosition": "topRight"}, expect=[200, 201], observe=obs(),
           capture={"theme_id": {"json": "id", "kind": "id"}})
    s.get("theme-get", "/admin-ng/themes/${theme_id}.json")
    s.step("theme-delete", "DELETE", "/admin-ng/themes/${theme_id}", expect=[200, 204], observe={"body": "none"})
    s.step("delete-file", "DELETE", "/staticfiles/${file_id}", expect=[200, 204, 404], observe={"body": "none"})
    s.get("get-after-delete", "/staticfiles/${file_id}", accept="*/*", expect=404, observe=obs(()))
    s.step("upload-no-file", "POST", "/staticfiles", multipart=[part("x", "y")], expect=400, observe=obs(()))
    s.get("url-unknown", "/staticfiles/00000000-0000-0000-0000-000000000000/url", accept="*/*", expect=[200, 404], observe={"headers": ["Content-Type"], "body": "text"})


def small_services():
    s = S("misc", "misc-small-services", "Small external endpoints: URL signing, Tobira, studio API, redirect, working file repository, LTI service, adopter registration, user settings and the list of REST docs.", ["read-only"])
    s.get("signing-accepts-unsigned", "/signing/accepts", query={"baseUrl": "${base_url}/static/x.mp4"}, accept="*/*", observe={"headers": ["Content-Type"], "body": "text"})
    s.get("signing-accepts-missing", "/signing/accepts", accept="*/*", expect=[400, 500], observe={"body": "none"})   # the NPE message text depends on JIT state ("helpful NPE messages")
    s.get("signing-sign-missing", "/signing/sign", accept="*/*", expect=[400, 500], observe={"body": "none"})
    s.get("signing-sign", "/signing/sign", query={"url": "${base_url}/static/x.mp4"}, accept="*/*", expect=[200, 400, 500], observe={"body": "none"})
    s.get("tobira-version", "/tobira/version")
    s.get("tobira-stats", "/tobira/stats", observe={"headers": ["Content-Type"], "body": "none"})
    s.step("tobira-stats-post", "POST", "/tobira/stats", json={"statistics": []}, expect=[200, 204, 400, 500], observe=obs(()))
    s.get("tobira-harvest-no-args", "/tobira/harvest", expect=[400], observe=obs(()))
    s.get("tobira-harvest", "/tobira/harvest", query={"preferredAmount": "5", "since": "0"}, expect=[200, 400], observe={"headers": ["Content-Type"], "body": "none"})
    s.get("tobira-callback", "/tobira/callback/not-a-token", accept="*/*", expect=[200, 400, 404, 500], observe=obs(()))
    s.get("studio-series", "/studio-api/series.json")
    s.step("redirect-no-target", "POST", "/redirect/get", form={}, expect=[400], observe=obs(()))
    s.step("redirect-target", "POST", "/redirect/get", form={"target": "${base_url}/admin-ui/index.html"}, expect=[200, 303, 400, 403], observe={"headers": ["Content-Type", "Location"], "body": "none"})
    s.get("files-list-unknown", "/files/list/nope.json", expect=[200, 404], observe=obs(()))
    s.get("files-uri", "/files/uri/mp/el", accept="*/*", expect=[200, 404], observe={"body": "text"})
    s.get("files-uri-name", "/files/uri/mp/el/name.mp4", accept="*/*", expect=[200, 404], observe={"body": "text"})
    s.get("files-collection-uri", "/files/collectionuri/c/f.txt", accept="*/*", expect=[200, 404], observe={"body": "text"})
    s.get("files-collection-missing", "/files/collection/c/f.txt", accept="*/*", expect=404, observe=obs(()))
    s.get("files-element-missing", "/files/mediapackage/mp/el", accept="*/*", expect=404, observe=obs(()))
    s.get("files-element-name-missing", "/files/mediapackage/mp/el/file.mp4", accept="*/*", expect=404, observe=obs(()))
    s.get("lti-new-metadata", "/lti-service/new/metadata")
    s.get("lti-gui-new-metadata", "/lti-service-gui/new/metadata")
    s.get("lti-jobs-no-series", "/lti-service/jobs", expect=[400, 500], observe={"body": "none"})
    s.get("lti-metadata-unknown", "/lti-service/does-not-exist/metadata", expect=[403, 404, 500], observe={"body": "none"})
    s.step("lti-create-bad", "POST", "/lti-service", multipart=[part("metadata", "{}")], expect=[400, 500], observe={"body": "none"})
    s.get("lti-root", "/lti", observe=obs())
    s.get("adopter-latest-tou", "/admin-ng/adopter/latestToU", accept="*/*", observe={"headers": ["Content-Type"], "body": "none"})
    s.get("adopter-up-to-date", "/admin-ng/adopter/isUpToDate", accept="*/*", observe={"headers": ["Content-Type"], "body": "text"})
    s.get("adopter-registration", "/admin-ng/adopter/registration", accept="*/*", expect=[200, 404, 500], observe={"body": "none"})
    s.get("adopter-statistics", "/admin-ng/adopter/statistics", observe={"headers": ["Content-Type"], "body": "none"})
    s.get("services-sanitize-get", "/services/sanitize", accept="*/*", expect=[404, 405], observe=obs(()))
    s.get("runtime-info", "/info/me.json", observe=obs())
    s.get("editor-metadata-unknown", "/editor/does-not-exist/metadata.json", expect=[404, 400, 500], observe={"body": "none"})
    s.get("editor-edit-unknown", "/editor/does-not-exist/edit.json", expect=[404, 400, 500], observe={"body": "none"})
    s.step("editor-lock-unknown", "POST", "/editor/does-not-exist/lock", json={"user": "admin", "uuid": "x"}, expect=[404, 400, 409, 415, 500, 200], observe={"body": "none"})
    s.get("sysinfo-bundles-prefix", "/sysinfo/bundles/version", query={"prefix": "opencast"})
    s.get("playlists-service-xml", "/playlists/playlists.xml", accept="*/*", observe={"headers": ["Content-Type"], "body": "xml"})
    s.get("playlists-service-bad-id", "/playlists/not-a-uuid.json", expect=[400, 404], observe=obs(()))
    s.get("job-list", "/admin-ng/job/jobs.json", query={"limit": "1", "offset": "0", "sort": "id:ASC"}, observe={"headers": ["Content-Type"], "body": "none"})
    s.get("job-filters", "/admin-ng/resources/jobs/filters.json")
