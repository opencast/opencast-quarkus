"""Structural diff of normalised observations, and its readable rendering."""
import difflib
import json

from . import paths


def diff_observations(expected, actual):
    """Return a list of difference dicts: {step, kind, path, expected, actual} or {step, kind: 'text', lines}."""
    out = []
    exp = {o["step"]: o for o in expected}
    act = {o["step"]: o for o in actual}
    for step in [o["step"] for o in expected]:
        if step not in act:
            out.append({"step": step, "kind": "missing-step"})
            continue
        e, a = exp[step], act[step]
        if e.get("status") != a.get("status"):
            out.append({"step": step, "kind": "changed", "path": "status", "expected": e.get("status"), "actual": a.get("status")})
        if e.get("headers", {}) != a.get("headers", {}):
            _json_diff(step, "headers", e.get("headers", {}), a.get("headers", {}), out)
        if e.get("body_kind") != a.get("body_kind"):
            out.append({"step": step, "kind": "changed", "path": "body kind", "expected": e.get("body_kind"), "actual": a.get("body_kind")})
        elif e.get("body_kind") in ("xml", "text"):
            if e.get("body") != a.get("body"):
                lines = list(difflib.unified_diff(e.get("body") or [], a.get("body") or [], "expected", "actual", n=2, lineterm=""))
                out.append({"step": step, "kind": "text", "path": "body", "lines": lines})
        else:
            _json_diff(step, "body", e.get("body"), a.get("body"), out)
    for step in act:
        if step not in exp:
            out.append({"step": step, "kind": "extra-step"})
    return out


def _json_diff(step, path, e, a, out):
    if isinstance(e, dict) and isinstance(a, dict):
        for k in e:
            if k not in a:
                out.append({"step": step, "kind": "missing", "path": _join(path, k), "expected": e[k]})
            else:
                _json_diff(step, _join(path, k), e[k], a[k], out)
        for k in a:
            if k not in e:
                out.append({"step": step, "kind": "extra", "path": _join(path, k), "actual": a[k]})
    elif isinstance(e, list) and isinstance(a, list):
        for i in range(max(len(e), len(a))):
            p = "%s[%d]" % (path, i)
            if i >= len(a):
                out.append({"step": step, "kind": "missing", "path": p, "expected": e[i]})
            elif i >= len(e):
                out.append({"step": step, "kind": "extra", "path": p, "actual": a[i]})
            else:
                _json_diff(step, p, e[i], a[i], out)
    elif e != a or type(e) is not type(a):
        out.append({"step": step, "kind": "changed", "path": path, "expected": e, "actual": a})


def _join(path, key):
    return "%s.%s" % (path, key)


def _short(v, n=160):
    s = json.dumps(v, ensure_ascii=False, sort_keys=True)
    return s if len(s) <= n else s[:n] + " ...(%d chars)" % len(s)


def render(diffs, indent="    "):
    lines = []
    for d in diffs:
        k, where = d["kind"], "[%s] " % d["step"]
        if k == "changed":
            lines.append("%s%s%s" % (indent, where, d["path"]))
            lines.append("%s  - expected: %s" % (indent, _short(d["expected"])))
            lines.append("%s  + actual:   %s" % (indent, _short(d["actual"])))
        elif k == "missing":
            lines.append("%s%s%s  (missing in actual)" % (indent, where, d["path"]))
            lines.append("%s  - expected: %s" % (indent, _short(d["expected"])))
        elif k == "extra":
            lines.append("%s%s%s  (not in expected)" % (indent, where, d["path"]))
            lines.append("%s  + actual:   %s" % (indent, _short(d["actual"])))
        elif k == "text":
            lines.append("%s%s%s" % (indent, where, d["path"]))
            lines.extend("%s  %s" % (indent, l) for l in d["lines"])
        elif k == "missing-step":
            lines.append("%s%sstep did not run / was not observed" % (indent, where))
        elif k == "extra-step":
            lines.append("%s%sstep observed but not in the expected recording" % (indent, where))
    return lines
