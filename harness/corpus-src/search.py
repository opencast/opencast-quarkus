"""Area search: OAI-PMH protocol, search service without data, shipped UI configuration files served under /ui/config."""
import glob
import os
import sys
from lib import S, obs, JSON, part

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "tools"))
import oldopencast

OC = oldopencast.path()
XML = {"headers": ["Content-Type"], "body": "xml"}


def build():
    oaipmh()
    search_empty()
    ui_config()


def oaipmh():
    s = S("search", "oaipmh-protocol", "OAI-PMH repository protocol on the (empty) default repository: Identify, formats, sets, identifiers, records and the protocol error codes. "
          "No shipped workflow publishes to OAI-PMH, so record contents are not covered (see corpus README).", ["oaipmh", "read-only"])
    s.rule("oai-response-date", "regex", "responseDate is wall-clock; already covered by the ISO timestamp rule, listed for completeness.", pattern="<responseDate>[^<]*</responseDate>", replace="<responseDate/>", fields=["$xml"]) if False else None
    for base in ("/oaipmh", "/oaipmh/default"):
        tag = base.strip("/").replace("/", "-")
        for i, q in [("identify", {"verb": "Identify"}), ("formats", {"verb": "ListMetadataFormats"}), ("sets", {"verb": "ListSets"}),
                     ("identifiers", {"verb": "ListIdentifiers", "metadataPrefix": "oai_dc"}), ("records-dc", {"verb": "ListRecords", "metadataPrefix": "oai_dc"}),
                     ("records-matterhorn", {"verb": "ListRecords", "metadataPrefix": "matterhorn"}), ("records-inlined", {"verb": "ListRecords", "metadataPrefix": "matterhorn-inlined"}),
                     ("record-missing", {"verb": "GetRecord", "metadataPrefix": "oai_dc", "identifier": "oai:localhost:does-not-exist"}),
                     ("record-no-id", {"verb": "GetRecord", "metadataPrefix": "oai_dc"}),
                     ("bad-verb", {"verb": "Nope"}), ("no-verb", {}), ("bad-format", {"verb": "ListRecords", "metadataPrefix": "nope"}),
                     ("from-until", {"verb": "ListRecords", "metadataPrefix": "oai_dc", "from": "2020-01-01", "until": "2021-01-01"}),
                     ("bad-date", {"verb": "ListRecords", "metadataPrefix": "oai_dc", "from": "yesterday"}),
                     ("bad-token", {"verb": "ListRecords", "resumptionToken": "garbage"}),
                     ("illegal-arg", {"verb": "Identify", "extra": "1"})]:
            s.get("%s-%s" % (tag, i), base, query=q, accept="*/*", expect=[200, 400, 404, 500], observe=XML)
    s.step("post-identify", "POST", "/oaipmh", form={"verb": "Identify"}, expect=[200, 400, 404, 405], observe=XML)
    s.get("info", "/oaipmhinfo", accept="*/*", expect=[200, 404], observe={"body": "none"})


def search_empty():
    s = S("search", "search-service-queries", "Search service parameter handling on data-independent queries (unknown ids, bad paging, sorting); data-dependent queries are in workflow-publish-engage-oaipmh.", ["search", "read-only"])
    s.get("episode-none", "/search/episode.json", query={"id": "00000000-0000-0000-0000-000000000000"})
    s.get("episode-no-args-limit", "/search/episode.json", query={"limit": "0"}, observe={"headers": ["Content-Type"], "body": "none"})
    s.get("episode-bad-limit", "/search/episode.json", query={"limit": "abc"}, expect=[200, 400, 500], observe={"headers": ["Content-Type"], "body": "none"})
    s.get("episode-negative-offset", "/search/episode.json", query={"offset": "-1"}, expect=[200, 400, 500], observe={"headers": ["Content-Type"], "body": "none"})
    s.get("episode-xml", "/search/episode.xml", accept="*/*", expect=[200, 404, 406], observe={"headers": ["Content-Type"], "body": "xml"})
    s.get("episode-text", "/search/episode.json", query={"q": "ocharness-no-such-text-anywhere"})
    s.get("episode-sort-title", "/search/episode.json", query={"q": "ocharness-no-such-text-anywhere", "sort": "title asc"})
    s.get("episode-sort-bad-order", "/search/episode.json", query={"sort": "title sideways"}, expect=400, observe=obs(()))
    s.get("series-none", "/search/series.json", query={"id": "does-not-exist"})
    s.get("series-text", "/search/series.json", query={"q": "ocharness-no-such-text-anywhere", "limit": "3", "offset": "0"})
    s.get("series-sort-bad", "/search/series.json", query={"sort": "bogus"}, expect=400, observe=obs(()))
    s.get("series-xml", "/search/series.xml", accept="*/*", expect=[200, 404, 406], observe={"headers": ["Content-Type"], "body": "xml"})


def ui_config():
    s = S("search", "ui-config-files", "Shipped UI configuration files (etc/ui-config/mh_default_org) served through /ui/config/<component>/<file>, plus unknown components / paths.", ["static", "shipped-config", "read-only"])
    root = os.path.join(OC, "etc/ui-config/mh_default_org")
    for f in sorted(glob.glob(root + "/*/*")):
        comp, name = f[len(root) + 1:].split("/", 1)
        binary = name.endswith((".jpg", ".png"))
        s.get("%s-%s" % (comp, name), "/ui/config/%s/%s" % (comp, name), accept="*/*", observe={"headers": ["Content-Type"], "body": "none" if binary else "auto"} if binary else obs())
    s.get("unknown-component", "/ui/config/nope/config.json", accept="*/*", expect=404, observe=obs(()))
    s.get("path-traversal", "/ui/config/paella8/../../etc/passwd", accept="*/*", expect=[400, 403, 404, 500], observe={"body": "none"})
