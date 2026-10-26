"""Normalisers: make two runs comparable. Every rule is documented in ../normalizers/README.md.

Rule sources, in order: built-in dynamic rules (ids, hosts), ../normalizers/rules.json, scenario "normalize" block.
Pipeline per observed body:
  1. parse (json / xml / text)
  2. structural rules on the raw value: drop, sort (sort keys are computed on a masked copy so that generated ids do
     not influence the order)
  3. string rules on every string: captured ids -> <id:name>, hosts -> <base>, other UUIDs -> <uuid:N> (numbered by
     first appearance in the normalised, sorted output), timestamps, versions, regex rules
  4. serialise canonically (json: sorted keys; xml: C14N 2.0, one element per line)
"""
import copy
import fnmatch
import json
import os
import re
import xml.etree.ElementTree as ET

from . import paths

UUID = re.compile(r"[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
HERE = os.path.dirname(os.path.abspath(__file__))
DEFAULT_RULES = os.path.join(HERE, "..", "normalizers", "rules.json")


def load_rules(extra=None):
    with open(DEFAULT_RULES, encoding="utf-8") as f:
        rules = json.load(f)["rules"]
    return rules + list((extra or {}).get("rules", []))


class Normalizer:
    """One instance per run (and side): the id/uuid maps are consistent within it."""

    def __init__(self, rules, base_urls=(), ids=None):
        self.rules = [r for r in rules if not r.get("disabled")]
        self.ids = ids if ids is not None else {}   # raw value -> name   (captures with kind "id"); live dict, filled during the run
        self.uuids = {}                             # raw uuid -> number
        self.hosts = []
        for b in base_urls:
            m = re.match(r"(https?)://([^/]+)", b)
            if m:
                self.hosts.append(m.group(0))       # http://localhost:8080
                self.hosts.append(m.group(2))       # localhost:8080
            elif b:                                 # alias given as host[:port]
                self.hosts += ["http://" + b, "https://" + b, b]
        self.hosts.sort(key=len, reverse=True)
        self.regex = [(re.compile(r["pattern"], _flags(r)), r["replace"], r) for r in self.rules if r["type"] == "regex"]
        self.b64 = [(re.compile(r["pattern"], _flags(r)), r) for r in self.rules if r["type"] == "regex-base64"]
        # whole-token match only, so that a numeric id such as 588 does not rewrite 15880 or 2026-10-15T13:58
        self._num_ids = {raw: name for raw, name in self.ids.items() if raw.isdigit() and len(raw) >= 3}
        self._id_patterns = [(self._id_regex(raw), name)
                             for raw, name in sorted(self.ids.items(), key=lambda kv: -len(kv[0])) if raw]

    @staticmethod
    def _id_regex(raw):
        if UUID.fullmatch(raw):   # a UUID is unambiguous: also inside role names such as ROLE_EPISODE_<ID>_READ (upper-cased by the system)
            return re.compile(r"(?<![0-9a-fA-F-])%s(?![0-9a-fA-F-])" % re.escape(raw), re.I)
        if raw.isdigit():         # numeric ids: whole token only (588 must not match 15880 or 2026-10-15T13:58)
            return re.compile(r"(?<![\w-])%s(?![\w-])" % re.escape(raw))
        # random generated strings (hex8 tags, user / group / agent names built from them, e.g. "acl-1a2b3c4d", "g1a2b3c4d", "ROLE_USER_U1A2B3C4D"): anywhere, case-insensitive
        return re.compile(re.escape(raw), re.I)

    # -- strings ----------------------------------------------------------------------------------------------
    def string(self, s, numbering=True, field=None):
        for rx, rule in self.b64:      # base64 payloads (iCalendar ATTACH) are decoded first so that ids inside them are normalised too
            if _applies(rule, field):
                s = rx.sub(_decode_group1, s)
        for raw, name in self._id_patterns:
            s = raw.sub("<id:%s>" % name, s)
        for h in self.hosts:
            s = s.replace(h, "<base>" if h.startswith("http") else "<host>")
        for rx, repl, rule in self.regex:
            if _applies(rule, field):
                s = rx.sub(repl, s)
        if numbering:
            s = UUID.sub(self._uuid, s)
        else:
            s = UUID.sub("<uuid>", s)
        return s

    def _uuid(self, m):
        k = m.group(0).lower()
        return "<uuid:%d>" % self.uuids.setdefault(k, len(self.uuids) + 1)

    # -- structures ---------------------------------------------------------------------------------------------
    def json_value(self, value):
        value = copy.deepcopy(value)
        for r in self.rules:
            if r["type"] == "json-drop":
                for pat in r["paths"]:
                    _drop(value, pat)
        for r in self.rules:
            if r["type"] == "json-drop-where":
                for pat in r["paths"]:
                    for _, _, v, _ in list(paths.walk(value, paths.parse(pat))):
                        if isinstance(v, dict) and all(v.get(k) not in vals for k, vals in r.get("unless", {}).items()):
                            for key in r["keys"]:
                                v.pop(key, None)
        for r in self.rules:
            if r["type"] == "json-sort":
                for pat in r["paths"]:
                    self._sort(value, pat, r.get("by"))
        for r in self.rules:
            if r["type"] == "json-epoch":
                for pat in r["paths"]:
                    for parent, key, v, _ in list(paths.walk(value, paths.parse(pat))):
                        if isinstance(v, (int, float)) and not isinstance(v, bool):
                            parent[key] = "<epoch-ms>"
        return self._strings(value)

    def _strings(self, v, field=None):
        if isinstance(v, str):
            return self.string(v, field=field)
        if isinstance(v, int) and not isinstance(v, bool) and self._num_ids and str(v) in self._num_ids:
            return "<id:%s>" % self._num_ids[str(v)]     # numeric database ids captured with kind "id" (>= 3 digits, see README)
        if isinstance(v, list):
            return [self._strings(x, field) for x in v]
        if isinstance(v, dict):
            return {self.string(k, field=None): self._strings(x, k) for k, x in sorted(v.items())}
        return v

    def _masked_key(self, item, by):
        if isinstance(by, list):
            return json.dumps([json.loads(self._masked_key(item, b)) for b in by])
        probe = paths.get(item, by) if by else item
        masked = self._strings_masked(probe)
        return json.dumps(masked, sort_keys=True)

    def _strings_masked(self, v):
        if isinstance(v, str):
            return self.string(v, numbering=False)
        if isinstance(v, list):
            return [self._strings_masked(x) for x in v]
        if isinstance(v, dict):
            return {k: self._strings_masked(x) for k, x in v.items()}
        return v

    def _sort(self, root, pattern, by):
        targets = [root] if pattern in ("$", "") else [v for _, _, v, _ in paths.walk(root, paths.parse(pattern))]
        for lst in targets:
            if isinstance(lst, list):
                lst.sort(key=lambda it: self._masked_key(it, by))

    # -- xml ----------------------------------------------------------------------------------------------------
    def xml_text(self, text):
        root = ET.fromstring(text)
        for r in self.rules:
            if r["type"] == "xml-sort":
                for el in root.iter():
                    if _local(el.tag) in r["elements"]:
                        el[:] = sorted(el, key=lambda c: self.string(
                            ET.canonicalize(ET.tostring(c, encoding="unicode"), strip_text=True), numbering=False))
            if r["type"] == "xml-drop":
                for el in root.iter():
                    for c in list(el):
                        if _local(c.tag) in r.get("elements", []):
                            el.remove(c)
                    for a in r.get("attributes", []):
                        for k in [k for k in el.attrib if _local(k) == a]:
                            del el.attrib[k]
        canon = ET.canonicalize(ET.tostring(root, encoding="unicode"), strip_text=True, rewrite_prefixes=True)
        canon = re.sub(r"(</[^>]+>|/>)(?=<)", r"\1\n", canon)          # one closing tag per line: readable diffs
        canon = re.sub(r"(<[^/!?][^>]*[^/]>)(?=<)", r"\1\n", canon)     # and one opening tag
        return self.string(canon, field="$xml").split("\n")

    def text_lines(self, text):
        lines = [self.string(l.rstrip(), field="$text") for l in text.replace("\r\n", "\n").split("\n")]
        for r in self.rules:
            if r["type"] == "text-sort-blocks":
                lines = _sort_blocks(lines, r["begin"], r["end"])
        return lines

    def body(self, kind, raw_bytes):
        """Return (kind, normalised) with kind in json / xml / text / binary / empty."""
        if not raw_bytes:
            return "empty", None
        # A declared content type that does not parse (error pages, mislabelled responses) is compared as text, not an error.
        if kind == "json":
            try:
                return "json", self.json_value(json.loads(raw_bytes.decode("utf-8")))
            except ValueError:
                kind = "text"
        if kind == "xml":
            try:
                return "xml", self.xml_text(raw_bytes.decode("utf-8"))
            except (ET.ParseError, ValueError):
                kind = "text"
        if kind == "text":
            return "text", self.text_lines(raw_bytes.decode("utf-8", "replace"))
        return "binary", {"bytes": len(raw_bytes)}


def _decode_group1(m):
    import base64
    try:
        text = base64.b64decode(m.group(1)).decode("utf-8", "replace")
    except ValueError:
        return m.group(0)
    return m.group(0)[:m.start(1) - m.start(0)] + text.replace("\r\n", "\n").replace("\n", "\\n") + m.group(0)[m.end(1) - m.start(0):]


def _sort_blocks(lines, begin, end):
    """Sort the blocks that start with the line `begin` and end with the line `end` (iCalendar VEVENTs, ...) by their normalised content; other lines keep their place."""
    out, i, first = [], 0, None
    blocks = []
    while i < len(lines):
        if lines[i] == begin:
            j = i
            while j < len(lines) and lines[j] != end:
                j += 1
            blocks.append(lines[i:j + 1])
            if first is None:
                first = len(out)
            i = j + 1
        else:
            out.append(lines[i])
            i += 1
    if first is None:
        return lines
    blocks.sort(key=lambda b: "\n".join(b))
    return out[:first] + [l for b in blocks for l in b] + out[first:]


def sniff(content_type, raw_bytes):
    ct = (content_type or "").lower()
    if "json" in ct:
        return "json"
    if "xml" in ct:
        return "xml"
    if ct.startswith("text/") or "javascript" in ct or "x-www-form" in ct:
        return "text"
    head = raw_bytes[:1].lstrip() if raw_bytes else b""
    if head in (b"{", b"["):
        return "json"
    if head == b"<":
        return "xml"
    return "binary"


def _flags(rule):
    return re.I if "i" in rule.get("flags", "") else 0


def _applies(rule, field):
    only = rule.get("fields")
    if not only:
        return True
    return any(fnmatch.fnmatch(field or "", p) for p in only)


def _local(tag):
    return tag.rsplit("}", 1)[-1].rsplit(":", 1)[-1]


def _drop(value, pattern):
    segs = paths.parse(pattern)
    hits = list(paths.walk(value, segs))
    for parent, key, _, _ in sorted(hits, key=lambda h: str(h[1]), reverse=True):
        if isinstance(parent, dict):
            parent.pop(key, None)
        elif isinstance(parent, list) and isinstance(key, int) and key < len(parent):
            parent[key] = "<dropped>"
