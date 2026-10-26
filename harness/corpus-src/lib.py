"""Tiny builder for corpus scenarios (P0-6).  The corpus itself is the generated JSON under ../corpus/<area>/;
this module only saves typing.  Usage: see build.py and the area modules next to it.  Python 3.9, standard library only."""
import json
import os

CORPUS = os.environ.get("CORPUS_OUT") or os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "corpus")   # CORPUS_OUT: build somewhere else (development variants)
JSON = {"Accept": "application/json"}
ALL = []


def obs(headers=("Content-Type",), **kw):
    d = {"headers": list(headers)} if headers else {}
    d.update(kw)
    d.setdefault("body", "auto")     # an empty observe spec means "not observed" to the runner
    return d


class S:
    def __init__(self, area, name, description, tags=(), poll_scale=None):
        self.area, self.name = area, name
        self.d = {"schema": 1, "name": name, "description": description, "level": "L2", "tags": [area] + list(tags),
                  "vars": {}, "steps": []}
        ALL.append(self)

    # -- declarations -----------------------------------------------------------------------------------------
    def uuid(self, name):
        self.d["vars"][name] = {"gen": "uuid", "id": True}
        return "${%s}" % name

    def now(self, name, offset_s, fmt="iso"):
        """wall clock + offset (whole minutes) as ISO-8601 UTC or epoch milliseconds; observations must normalise it"""
        self.d["vars"][name] = {"gen": "now", "offset_s": offset_s, "format": fmt}
        return "${%s}" % name

    def var(self, name, value):
        self.d["vars"][name] = value
        return "${%s}" % name

    def fixture(self, name, **spec):
        spec.setdefault("type", "ffmpeg-testsrc")
        self.d.setdefault("fixtures", {})[name] = spec
        return name

    def rule(self, rid, rtype, doc, **kw):
        self.d.setdefault("normalize", {"rules": []})["rules"].append(dict(id=rid, type=rtype, doc=doc, **kw))

    # -- steps ------------------------------------------------------------------------------------------------
    def step(self, id, method, path, *, desc=None, query=None, headers=None, json=None, form=None, body=None,
             ctype=None, multipart=None, expect="2xx", poll=None, capture=None, observe=None):
        req = {"method": method, "path": path}
        if query:
            req["query"] = query
        if headers:
            req["headers"] = headers
        for k, v in (("json", json), ("form", form), ("body", body), ("multipart", multipart)):
            if v is not None:
                req[k] = v
        if ctype:
            req["content_type"] = ctype
        st = {"id": id, "request": req, "expect": {"status": expect}}
        if desc:
            st["description"] = desc
        if poll:
            st["poll"] = poll
        if capture:
            st["capture"] = capture
        if observe is not None and observe is not False:
            st["observe"] = obs() if observe is True else (observe or obs(()))
        self.d["steps"].append(st)
        return st

    def get(self, id, path, observe=True, accept="application/json", expect="2xx", **kw):
        h = dict(kw.pop("headers", None) or {})
        if accept:
            h["Accept"] = accept
        return self.step(id, "GET", path, headers=h or None, expect=expect, observe=obs() if observe is True else observe, **kw)

    def save(self):
        d = os.path.join(CORPUS, self.area)
        os.makedirs(d, exist_ok=True)
        with open(os.path.join(d, self.name + ".json"), "w", encoding="utf-8") as f:
            json.dump(self.d, f, indent=2, ensure_ascii=False)
            f.write("\n")


def wait_event(s, id, event_var, state="SUCCEEDED", timeout=300):
    """External API: wait until the event's processing_state is `state` (404 until indexed)."""
    return s.step(id, "GET", "/api/events/" + event_var, headers=JSON, desc="Wait for processing_state %s (404 until the event is indexed)." % state,
                  poll={"until": {"json": "processing_state", "equals": state},
                        "fail_if": {"json": "processing_state", "in": [x for x in ("FAILED", "STOPPED") if x != state]},
                        "timeout_s": timeout, "interval_s": 3})


def part(name, value=None, **kw):
    d = {"name": name}
    if value is not None:
        d["value"] = value
    d.update(kw)
    return d


def jpart(name, obj):
    return {"name": name, "value": json.dumps(obj), "content_type": "application/json"}


# -- shared payload snippets ---------------------------------------------------------------------------------------
def acl_xml(*aces):
    return '<acl xmlns="http://org.opencastproject.security">' + "".join(
        "<ace><role>%s</role><action>%s</action><allow>%s</allow></ace>" % (r, a, str(al).lower()) for r, a, al in aces) + "</acl>"


ADMIN_ACL = [("ROLE_ADMIN", "read", True), ("ROLE_ADMIN", "write", True)]
API_ACL = [{"allow": True, "role": "ROLE_ADMIN", "action": "read"}, {"allow": True, "role": "ROLE_ADMIN", "action": "write"}]


def dc_xml(title, **extra):
    inner = "<dcterms:title>%s</dcterms:title>" % title + "".join("<dcterms:%s>%s</dcterms:%s>" % (k, v, k) for k, v in sorted(extra.items()))
    return ('<?xml version="1.0" encoding="UTF-8"?><dublincore xmlns="http://www.opencastproject.org/xsd/1.0/dublincore/" '
            'xmlns:dcterms="http://purl.org/dc/terms/">%s</dublincore>' % inner)


def regex_id(rx, kind="id", **kw):
    d = {"regex": rx, "kind": kind}
    d.update(kw)
    return d


UUID_RX = "([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})"


MEDIA = "../media/"
EP_DC = {"flavor": "dublincore/episode", "title": "EVENTS.EVENTS.DETAILS.CATALOG.EPISODE"}


def file_part(name, fixture=None, file=None, filename=None, content_type="application/octet-stream"):
    d = {"name": name, "content_type": content_type}
    if fixture:
        d["fixture"] = fixture
    if file:
        d["file"] = file
    if filename:
        d["filename"] = filename
    return d
