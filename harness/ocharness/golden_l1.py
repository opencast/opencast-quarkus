"""L1 golden files: format, validation and comparison. Design: ../docs/l1-golden.md.

The recorder (Java, runs on the old build's classpath) and the new module's test both emit a file of this format:
the first one is committed under harness/golden/l1/<suite>.json, the second is a build output. `compare` normalises
both with the shared rules and diffs them per case.
"""
import json

from . import diff, normalize


class GoldenError(Exception):
    pass


def load(path):
    with open(path, encoding="utf-8") as f:
        g = json.load(f)
    if g.get("schema") != 1 or g.get("level") != "L1" or not g.get("suite"):
        raise GoldenError("%s: not an L1 golden file (schema 1, level L1, suite required)" % path)
    seen = set()
    for c in g.get("cases", []):
        if "id" not in c or c["id"] in seen or "output" not in c:
            raise GoldenError("%s: case without id/output or duplicate id: %r" % (path, c.get("id")))
        seen.add(c["id"])
        if c["output"].get("kind") not in ("json", "xml", "text", "exception"):
            raise GoldenError("%s: case %s: output.kind must be json / xml / text / exception" % (path, c["id"]))
    return g


def _observations(g, norm):
    obs = []
    for c in g["cases"]:
        o = c["output"]
        kind, v = o["kind"], o.get("value")
        if kind == "json":
            body = norm.json_value(v)
        elif kind == "xml":
            body = norm.xml_text(v)
        elif kind == "text":
            body = norm.text_lines(v)
        else:   # exception: compare the class and (normalised) message
            kind, body = "json", norm.json_value({"exception": o.get("class"), "message": o.get("message")})
        obs.append({"step": c["id"], "status": 0, "body_kind": kind, "body": body})
    return obs


def compare(expected_path, actual_path, rules):
    e, a = load(expected_path), load(actual_path)
    if e["suite"] != a["suite"]:
        raise GoldenError("suite mismatch: %s vs %s" % (e["suite"], a["suite"]))
    # separate normalizers so id numbering is per side
    eo = _observations(e, normalize.Normalizer(rules))
    ao = _observations(a, normalize.Normalizer(rules))
    return diff.diff_observations(eo, ao)
