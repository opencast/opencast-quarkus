"""Area series: series through the External API, the Admin UI endpoints and the legacy series service."""
from lib import S, obs, JSON, part, jpart, acl_xml, dc_xml, regex_id, UUID_RX, ADMIN_ACL, API_ACL

XML = {"headers": ["Content-Type"], "body": "xml"}


def build():
    api_series()
    admin_series()
    legacy_series()


def api_series():
    s = S("series", "series-api-lifecycle", "External API series: create with metadata and ACL, read, list (filters, sort, paging), update metadata (whole and by type), "
          "ACL, properties, delete. Derived from the External API documentation and endpoints.yaml.", ["external-api", "crud"])
    sid = s.uuid("series_id")
    s.var("tag", "ocharness-series-api")
    s.step("create", "POST", "/api/series", headers=JSON, expect=201, observe=obs(("Content-Type", "Location")), capture={"series_id": {"json": "identifier", "kind": "id"}} if False else None,
           multipart=[jpart("metadata", [{"flavor": "dublincore/series", "fields": [
               {"id": "title", "value": "API series ${tag}"}, {"id": "creator", "value": ["Creator A", "Creator B"]},
               {"id": "description", "value": "Created by the harness"}, {"id": "subject", "value": ["testing"]},
               {"id": "language", "value": "eng"}, {"id": "license", "value": "CC-BY"}, {"id": "rightsHolder", "value": "Harness"},
               {"id": "publisher", "value": ["Pub"]}, {"id": "contributor", "value": ["Contrib"]}]}]),
               jpart("acl", API_ACL + [{"allow": True, "role": "ROLE_USER_X", "action": "read"}]), part("theme", "")])
    # the created id is server-generated: capture it from the response
    s.d["steps"][-1]["capture"] = {"series_id": {"json": "identifier", "kind": "id"}}
    del s.d["vars"]["series_id"]
    sid = "${series_id}"
    s.get("get", "/api/series/" + sid, observe=obs())
    s.get("get-with-acl", "/api/series/" + sid, query={"withacl": "true"})
    s.get("get-unknown", "/api/series/does-not-exist", expect=404, observe=obs(()))
    s.get("list-by-text", "/api/series", query={"filter": "textFilter:${tag}"})
    s.get("list-by-title", "/api/series", query={"filter": "title:API series ${tag}", "sort": "title:ASC", "limit": "5", "offset": "0"})
    s.get("list-by-creator", "/api/series", query={"filter": "creator:Creator A,textFilter:${tag}"})
    s.get("list-with-acl", "/api/series", query={"withacl": "true", "filter": "textFilter:${tag}"})
    s.get("list-sorted-desc", "/api/series", query={"sort": "created:DESC", "limit": "1", "filter": "textFilter:${tag}"})
    s.get("list-legacy-json", "/api/series/series.json", query={"filter": "textFilter:${tag}"})
    s.get("list-bad-sort", "/api/series", query={"sort": "nonsense:ASC"}, expect=[200, 400], observe=obs(()))
    s.get("metadata", "/api/series/" + sid + "/metadata")
    s.get("metadata-type", "/api/series/" + sid + "/metadata", query={"type": "dublincore/series"})
    s.get("metadata-type-unknown", "/api/series/" + sid + "/metadata", query={"type": "dublincore/nothing"}, expect=[400, 404], observe=obs(()))
    s.step("metadata-update-type", "PUT", "/api/series/" + sid + "/metadata", headers=JSON, query={"type": "dublincore/series"}, expect=200, observe=obs(),
           multipart=[jpart("metadata", [{"id": "title", "value": "API series ${tag} updated"}, {"id": "description", "value": "changed"}])])
    s.get("metadata-after-update", "/api/series/" + sid + "/metadata", query={"type": "dublincore/series"})
    s.step("metadata-update-all", "PUT", "/api/series/" + sid + "/metadata", headers=JSON, expect=[200, 400], observe=obs(),
           multipart=[jpart("metadata", [{"flavor": "dublincore/series", "fields": [{"id": "title", "value": "API series ${tag} v3"}]}])])
    s.step("metadata-delete-type", "DELETE", "/api/series/" + sid + "/metadata", headers=JSON, query={"type": "dublincore/series"}, expect=[204, 400, 403], observe=obs(()))
    s.get("acl", "/api/series/" + sid + "/acl")
    s.step("acl-update", "PUT", "/api/series/" + sid + "/acl", headers=JSON, expect=200, observe=obs(),
           multipart=[jpart("acl", API_ACL + [{"allow": True, "role": "ROLE_API_READER", "action": "read"}])])
    s.get("acl-after", "/api/series/" + sid + "/acl")
    s.get("properties", "/api/series/" + sid + "/properties")
    s.step("properties-update", "PUT", "/api/series/" + sid + "/properties", headers=JSON, expect=200, observe=obs(),
           multipart=[jpart("properties", {"harness": "yes", "answer": "42"})])
    s.get("properties-after", "/api/series/" + sid + "/properties")
    s.step("update-with-body", "PUT", "/api/series/" + sid, headers=JSON, expect=[200, 400, 404, 405], observe=obs(()),
           multipart=[jpart("metadata", [{"flavor": "dublincore/series", "fields": [{"id": "title", "value": "x"}]}])])
    s.step("delete", "DELETE", "/api/series/" + sid, headers=JSON, expect=[200, 204], observe=obs(()))
    s.get("get-after-delete", "/api/series/" + sid, expect=404, observe=obs(()))
    s.step("delete-again", "DELETE", "/api/series/" + sid, headers=JSON, expect=404, observe=obs(()))


def admin_series():
    s = S("series", "series-admin-lifecycle", "Admin UI series endpoints: new-series dialog data, create (urlencoded metadata), list/filters, metadata, access, theme, "
          "properties, hasEvents, delete. Request shapes from the Admin UI source (seriesSlice.ts) and browser recordings.", ["admin-ui", "crud"])
    s.var("tag", "ocharness-series-admin")
    s.get("new-metadata", "/admin-ng/series/new/metadata")
    s.get("new-themes", "/admin-ng/series/new/themes")
    s.get("configuration", "/admin-ng/series/configuration.json")
    s.get("tobira-page-missing-path", "/admin-ng/series/new/tobira/page", expect=[200, 400], observe=obs(()))
    meta = {"metadata": [{"flavor": "dublincore/series", "title": "EVENTS.SERIES.DETAILS.METADATA.CATALOG", "fields": [
        {"id": "title", "value": "Admin series ${tag}", "type": "text"}, {"id": "description", "value": "desc", "type": "text_long"},
        {"id": "language", "value": "deu", "type": "text"}, {"id": "creator", "value": ["Alice", "Bob"], "type": "mixed_text"}]}],
        "options": {}, "access": {"acl": {"ace": [{"action": "read", "allow": True, "role": "ROLE_ADMIN"}, {"action": "write", "allow": True, "role": "ROLE_ADMIN"},
                                                  {"action": "read", "allow": True, "role": "ROLE_USER"}]}}}
    import json
    s.step("create", "POST", "/admin-ng/series/new", form={"metadata": json.dumps(meta)}, expect=[200, 201], observe={"headers": ["Content-Type"], "body": "text"},
           capture={"series_id": regex_id(UUID_RX)})
    sid = "${series_id}"
    s.get("list-filtered", "/admin-ng/series/series.json", query={"filter": "textFilter:${tag}", "limit": "10", "offset": "0", "sort": "createdDateTime:DESC"})
    s.get("list-by-title", "/admin-ng/series/series.json", query={"filter": "title:Admin series ${tag}"})
    s.get("list-by-contributors", "/admin-ng/series/series.json", query={"filter": "contributors:Alice,textFilter:${tag}"})
    s.get("metadata", "/admin-ng/series/" + sid + "/metadata.json")
    s.step("metadata-update", "PUT", "/admin-ng/series/" + sid + "/metadata", form={"metadata": json.dumps([{"flavor": "dublincore/series", "title": "x", "fields": [
        {"id": "title", "value": "Admin series ${tag} edited", "type": "text"}]}])}, expect=[200, 201, 204], observe={"headers": ["Content-Type"], "body": "auto"})
    s.get("metadata-after", "/admin-ng/series/" + sid + "/metadata.json")
    s.get("access", "/admin-ng/series/" + sid + "/access.json")
    s.step("access-update", "POST", "/admin-ng/series/" + sid + "/access", form={"acl": json.dumps({"acl": {"ace": [
        {"action": "read", "allow": True, "role": "ROLE_ADMIN"}, {"action": "write", "allow": True, "role": "ROLE_ADMIN"}, {"action": "read", "allow": True, "role": "ROLE_ANONYMOUS"}]}}),
        "override": "false"}, expect=[200, 201, 204], observe={"headers": ["Content-Type"], "body": "auto"})
    s.get("access-after", "/admin-ng/series/" + sid + "/access.json")
    s.get("theme", "/admin-ng/series/" + sid + "/theme.json")
    s.step("theme-delete", "DELETE", "/admin-ng/series/" + sid + "/theme", expect=[200, 204, 404], observe={"body": "none"})
    s.get("has-events", "/admin-ng/series/" + sid + "/hasEvents.json")
    s.get("tobira-pages", "/admin-ng/series/" + sid + "/tobira/pages", expect=[200, 503], observe=obs(()), desc="Missing from contract/endpoints.yaml (reported); called by the Admin UI series details.")
    s.step("property-set", "POST", "/admin-ng/series/" + sid + "/property", form={"name": "harness", "value": "1"}, expect=[200, 201, 204], observe={"body": "auto"})
    s.get("property-get", "/admin-ng/series/" + sid + "/property/harness.json")
    s.get("properties", "/admin-ng/series/" + sid + "/properties")
    s.step("property-delete", "DELETE", "/admin-ng/series/" + sid + "/property/harness", expect=[200, 204], observe={"body": "none"})
    s.get("property-get-missing", "/admin-ng/series/" + sid + "/property/harness.json", expect=[404], observe=obs(()))
    s.step("delete", "DELETE", "/admin-ng/series/" + sid, expect=[200, 204], observe={"body": "none"})
    s.get("get-metadata-after-delete", "/admin-ng/series/" + sid + "/metadata.json", expect=[404, 200], observe=obs(()))
    s.step("delete-multiple-unknown", "POST", "/admin-ng/series/deleteSeries", json=["does-not-exist-1", "does-not-exist-2"], expect=[200, 400, 404], observe={"body": "auto"})


def legacy_series():
    s = S("series", "series-service-legacy", "The series service REST (node-to-node and used by capture agents / tools): create with DC XML and ACL, read as json/xml, ACL, "
          "elements, extended metadata, properties, counts, delete.", ["series-service", "crud"])
    s.var("tag", "ocharness-legacy-series")
    s.step("create", "POST", "/series", multipart=[part("series", dc_xml("Legacy ${tag}", creator="Me", subject="legacy")), part("acl", acl_xml(*ADMIN_ACL))],
           expect=201, observe={"headers": ["Content-Type", "Location"], "body": "xml"},
           capture={"series_id": regex_id("<dcterms:identifier>" + UUID_RX + "</dcterms:identifier>")})
    sid = "${series_id}"
    s.get("get-json", "/series/" + sid + ".json")
    s.get("get-xml", "/series/" + sid + ".xml", accept="*/*", observe={"headers": ["Content-Type"], "body": "xml"})
    s.get("acl-json", "/series/" + sid + "/acl.json")
    s.get("acl-xml", "/series/" + sid + "/acl.xml", accept="*/*", observe={"headers": ["Content-Type"], "body": "xml"})
    s.step("acl-update", "POST", "/series/" + sid + "/accesscontrol", form={"acl": acl_xml(*ADMIN_ACL, ("ROLE_X", "read", True))}, expect=[200, 204], observe={"body": "auto"})
    s.get("acl-after", "/series/" + sid + "/acl.json")
    s.step("property-set", "POST", "/series/" + sid + "/property", form={"name": "legacy", "value": "v1"}, expect=[200, 204], observe={"body": "auto"})
    s.get("property-get", "/series/" + sid + "/property/legacy.json", accept="*/*", observe={"body": "auto", "headers": ["Content-Type"]})
    s.get("properties", "/series/" + sid + "/properties.json")
    s.step("property-delete", "DELETE", "/series/" + sid + "/property/legacy", expect=[200, 204], observe={"body": "none"})
    s.step("element-put", "PUT", "/series/" + sid + "/elements/harness-element", body="element data", ctype="text/plain", form=None, expect=[200, 201, 204, 400, 415], observe={"body": "auto"})
    s.get("elements", "/series/" + sid + "/elements.json", expect=[200, 404])
    s.get("element-get", "/series/" + sid + "/elements/harness-element", accept="*/*", expect=[200, 404], observe={"headers": ["Content-Type"], "body": "text"})
    s.step("element-delete", "DELETE", "/series/" + sid + "/elements/harness-element", expect=[200, 204, 404], observe={"body": "none"})
    s.step("extended-metadata-create", "PUT", "/series/" + sid + "/extendedMetadata/ext-harness", form={"dc": dc_xml("Extended ${tag}")}, expect=[201, 204, 400, 500], observe={"headers": ["Content-Type"], "body": "text"})
    s.step("extended-metadata-update", "PUT", "/series/" + sid + "/extendedMetadata/ext-harness", form={"dc": dc_xml("Extended ${tag} 2")}, expect=[201, 204, 400, 500], observe={"headers": ["Content-Type"], "body": "text"})
    s.get("extended-metadata-element", "/series/" + sid + "/elements/ext-harness", accept="*/*", expect=[200, 404], observe={"headers": ["Content-Type"], "body": "text"})
    s.get("count", "/series/count", accept="*/*", observe=None)
    s.get("all-in-range-no-args", "/series/allInRangeAdministrative.json", expect=[400], observe=obs(()))
    s.get("unknown-json", "/series/does-not-exist.json", expect=404, observe=obs(()))
    s.step("delete", "DELETE", "/series/" + sid, expect=[200, 204], observe={"body": "none"})
    s.get("get-after-delete", "/series/" + sid + ".json", expect=404, observe=obs(()))
    s.step("delete-again", "DELETE", "/series/" + sid, expect=404, observe=obs(()))
