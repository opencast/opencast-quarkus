"""Scenario loading, validation and templating. Format documented in ../docs/scenario-format.md."""
import json
import os
import re
import uuid
import xml.etree.ElementTree as ET

from . import paths

TOP_KEYS = {"schema", "name", "description", "level", "tags", "vars", "fixtures", "normalize", "steps"}
STEP_KEYS = {"id", "description", "request", "expect", "poll", "capture", "observe"}
REQ_KEYS = {"method", "path", "query", "headers", "json", "form", "body", "content_type", "multipart"}
VAR = re.compile(r"\$\{([A-Za-z_][\w.-]*)\}")


class ScenarioError(Exception):
    pass


def load(path):
    with open(path, encoding="utf-8") as f:
        sc = json.load(f)
    sc["_path"] = os.path.abspath(path)
    sc.setdefault("name", os.path.splitext(os.path.basename(path))[0])
    validate(sc)
    return sc


def validate(sc):
    def bad(msg):
        raise ScenarioError("%s: %s" % (sc.get("name", "?"), msg))

    for k in sc:
        if k not in TOP_KEYS and not k.startswith("_"):
            bad("unknown top-level key %r" % k)
    if sc.get("schema", 1) != 1:
        bad("unsupported schema")
    if not sc.get("steps"):
        bad("no steps")
    seen = set()
    for i, st in enumerate(sc["steps"]):
        for k in st:
            if k not in STEP_KEYS:
                bad("step %d: unknown key %r" % (i, k))
        if "id" not in st or st["id"] in seen:
            bad("step %d: missing or duplicate id" % i)
        seen.add(st["id"])
        req = st.get("request")
        if not req or "method" not in req or "path" not in req:
            bad("step %s: request needs method and path" % st["id"])
        for k in req:
            if k not in REQ_KEYS:
                bad("step %s: unknown request key %r" % (st["id"], k))
        for name, c in st.get("capture", {}).items():
            if not any(k in c for k in ("json", "xpath", "regex", "header", "status")):
                bad("step %s: capture %s needs json / xpath / regex / header" % (st["id"], name))


def initial_vars(sc, overrides):
    """vars: plain value, or {"gen": "uuid"|"hex8", "id": bool}, or {"value": ..., "id": bool}. Returns (values, id_names)."""
    values, id_names = {}, {}
    for name, spec in sc.get("vars", {}).items():
        if isinstance(spec, dict):
            if spec.get("gen") == "uuid":
                v = str(uuid.uuid4())
            elif spec.get("gen") == "hex8":
                v = uuid.uuid4().hex[:8]
                while v.isdigit():      # an all-digit value would be treated as a numeric id by the normaliser
                    v = uuid.uuid4().hex[:8]
            elif spec.get("gen") == "now":      # wall clock + offset: {"gen": "now", "offset_s": 7200, "format": "iso" | "ms"}; observations must normalise the result
                import time
                t = time.time() + float(spec.get("offset_s", 0))
                t = int(t // 60 * 60)           # whole minutes, so that iso and ms forms agree
                v = str(t * 1000) if spec.get("format") == "ms" else time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(t))
            else:
                v = spec["value"]
            if spec.get("id"):
                id_names[name] = v
        else:
            v = spec
        values[name] = v
    for k, v in (overrides or {}).items():
        values[k] = v
        if k in id_names:           # an overridden id variable is still an id for the normaliser
            id_names[k] = v
    return values, id_names


def subst(obj, values):
    if isinstance(obj, str):
        def rep(m):
            if m.group(1) not in values:
                raise ScenarioError("undefined variable ${%s}" % m.group(1))
            return str(values[m.group(1)])
        return VAR.sub(rep, obj)
    if isinstance(obj, list):
        return [subst(x, values) for x in obj]
    if isinstance(obj, dict):
        return {k: subst(v, values) for k, v in obj.items()}
    return obj


def status_matches(spec, status):
    for s in (spec if isinstance(spec, list) else [spec]):
        if isinstance(s, int) and s == status:
            return True
        if isinstance(s, str) and len(s) == 3 and s.endswith("xx") and int(s[0]) == status // 100:
            return True
    return False


def extract(spec, resp, parsed):
    """Evaluate one capture / condition source against a Response. Returns None when absent."""
    if "status" in spec:
        return resp.status
    if "header" in spec:
        return resp.header(spec["header"])
    if "json" in spec:
        return paths.get(parsed["json"], spec["json"]) if parsed["json"] is not None else None
    if "xpath" in spec:
        root = parsed["xml"]
        if root is None:
            return None
        ns = spec.get("ns", {})
        el = root.find(spec["xpath"], ns) if spec["xpath"] != "." else root
        if el is None:
            return None
        return el.get(spec["attr"]) if "attr" in spec else (el.text or "")
    if "regex" in spec:
        m = re.search(spec["regex"], resp.body.decode("utf-8", "replace"))
        return m.group(spec.get("group", 1) if m and m.re.groups else 0) if m else None
    return None


def condition_holds(cond, resp, parsed):
    """cond: a source (json / xpath / header / status / regex) plus equals | in | exists | matches."""
    v = extract(cond, resp, parsed)
    if "exists" in cond:
        return (v is not None) == bool(cond["exists"])
    if v is None:
        return False
    if "equals" in cond:
        return v == cond["equals"]
    if "in" in cond:
        return v in cond["in"]
    if "matches" in cond:
        return re.search(cond["matches"], str(v)) is not None
    return True


def parse_body(resp):
    ct = (resp.header("Content-Type") or "").lower()
    js = xm = None
    text = resp.body[:1].lstrip() if resp.body else b""
    if resp.body and ("json" in ct or text in (b"{", b"[")):
        try:
            js = json.loads(resp.body.decode("utf-8"))
        except ValueError:
            pass
    if resp.body and js is None and ("xml" in ct or text == b"<"):
        try:
            xm = ET.fromstring(resp.body.decode("utf-8"))
        except ET.ParseError:
            pass
    return {"json": js, "xml": xm}
