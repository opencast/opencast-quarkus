#!/usr/bin/env python3
"""Reduce a JaCoCo XML report of the reference to the external-contract paths of contract/endpoints.yaml.

Usage: python3 -I tools/jacoco-contract-report.py --xml jacoco.xml [--endpoints contract/endpoints.yaml]
                                                  [--out-md report.md] [--out-csv report.csv] [--classification external]

For every endpoint method of the inventory (JAX-RS handler `java:` in class `file:`) it looks up the method in the
JaCoCo report (including synthetic lambda$<name>$N methods) and reports whether it was executed and with what
instruction / line coverage. Servlets are reported at class level. "Executed" means: at least one instruction of the
handler ran during the corpus. Code below the handlers (services, helpers) is not attributed to an endpoint here; the
unreduced XML/CSV of JaCoCo remains the place to look at that. Output rows are sorted, so reports diff cleanly.

Only the Python 3 standard library is used. endpoints.yaml is parsed line by line (the file is generated in a fixed
flow-map layout by tools/make-endpoints.py), not with a YAML library.
"""
import argparse
import csv
import os
import re
import sys
import xml.etree.ElementTree as ET
from collections import defaultdict

CLASS_RE = re.compile(r'^\s{2}- module: "([^"]*)"')
FIELD_RE = re.compile(r'^\s{4}(class|file|base_path|class_classification|client): (?:"([^"]*)"|(null))')
ENDPOINT_RE = re.compile(r'^\s{6}- \{(.*)\}\s*$')
SERVLET_RE = re.compile(r'^\s{2}- \{module: "([^"]*)", class: "([^"]*)", pattern: "([^"]*)", classification: "([^"]*)"(?:, client: "([^"]*)")?')
KV_RE = re.compile(r'(\w+): (?:"((?:[^"\\]|\\.)*)"|([^,}\s]+))')


def parse_endpoints(path):
    classes, servlets, cur, section = [], [], None, None
    with open(path, encoding="utf-8") as f:
        for line in f:
            if re.match(r"^classes:", line):
                section = "classes"
            elif re.match(r"^servlets:", line):
                section, cur = "servlets", None
            elif re.match(r"^(static_aliases|manual):", line):
                section, cur = None, None
            elif section == "classes":
                m = CLASS_RE.match(line)
                if m:
                    cur = {"module": m.group(1), "endpoints": []}
                    classes.append(cur)
                    continue
                m = FIELD_RE.match(line)
                if m and cur is not None:
                    cur[m.group(1)] = m.group(2)
                    continue
                m = ENDPOINT_RE.match(line)
                if m and cur is not None:
                    ep = {k: (a if a is not None else b) for k, a, b in KV_RE.findall(m.group(1))}
                    cur["endpoints"].append(ep)
            elif section == "servlets":
                m = SERVLET_RE.match(line)
                if m:
                    servlets.append({"module": m.group(1), "class": m.group(2), "pattern": m.group(3),
                                     "classification": m.group(4), "client": m.group(5) or ""})
    return classes, servlets


def fqn_from_file(path):
    m = re.search(r"src/main/java/(.+)\.java$", path or "")
    return m.group(1) if m else None


def load_jacoco(path):
    """-> {class_internal_name: {"counters": {...}, "methods": {name: [counters...]}}}"""
    out = {}
    for _, el in ET.iterparse(path):
        if el.tag != "class":
            continue
        methods = defaultdict(list)
        for m in el.findall("method"):
            methods[m.get("name")].append(counters(m))
        out[el.get("name")] = {"counters": counters(el), "methods": methods}
        el.clear()
    return out


def counters(el):
    return {c.get("type"): (int(c.get("missed")), int(c.get("covered"))) for c in el.findall("counter")}


def merge(cs):
    tot = defaultdict(lambda: [0, 0])
    for c in cs:
        for t, (m, v) in c.items():
            tot[t][0] += m
            tot[t][1] += v
    return {t: tuple(v) for t, v in tot.items()}


def pct(c, t):
    m, v = c.get(t, (0, 0))
    return "" if m + v == 0 else "%.0f" % (100.0 * v / (m + v))


def method_counters(entry, java):
    """Counters of the handler plus its synthetic lambdas (lambda$<name>$N) in the class and its inner classes."""
    cs = list(entry["methods"].get(java, []))
    cs += [c for n, lst in entry["methods"].items() if n.startswith("lambda$%s$" % java) for c in lst]
    return merge(cs) if cs else None


def build_rows(classes, servlets, jac, wanted):
    rows = []
    by_simple = defaultdict(list)
    for name in jac:
        by_simple[name.rsplit("/", 1)[-1]].append(name)
    for c in classes:
        fq = fqn_from_file(c.get("file"))
        entry = jac.get(fq) if fq else None
        # anonymous / inner classes of the endpoint class hold the bodies of some handlers (lambdas are in the outer class)
        for ep in c["endpoints"]:
            cl = ep.get("classification", c.get("class_classification"))
            if wanted and cl not in wanted:
                continue
            row = {"module": c["module"], "class": c.get("class"), "method": ep.get("method"), "path": ep.get("path"),
                   "java": ep.get("java"), "classification": cl, "client": c.get("client") or "", "status": "", "instr_pct": "", "line_pct": ""}
            if entry is None:
                row["status"] = "class-not-in-report"
            else:
                java, inherited = ep.get("java") or "", re.match(r"^(\S+) \(from (\w+)\)$", ep.get("java") or "")
                if inherited:   # handler declared in an abstract base class: look it up there
                    java = inherited.group(1)
                    bases = by_simple.get(inherited.group(2), [])
                    entry2 = {"methods": defaultdict(list)}
                    for b in bases:
                        for n, lst in jac[b]["methods"].items():
                            entry2["methods"][n] += lst
                    mc = method_counters(entry2, java)
                else:
                    mc = method_counters(entry, java)
                if mc is None:
                    row["status"] = "method-not-in-report"
                else:
                    row["instr_pct"], row["line_pct"] = pct(mc, "INSTRUCTION"), pct(mc, "LINE")
                    row["status"] = "executed" if mc.get("INSTRUCTION", (0, 0))[1] > 0 else "not-executed"
            rows.append(row)
    for s in servlets:
        if wanted and s["classification"] not in wanted:
            continue
        names = by_simple.get(s["class"], [])
        row = {"module": s["module"], "class": s["class"], "method": "*", "path": s["pattern"], "java": "(servlet, class level)",
               "classification": s["classification"], "client": s["client"], "status": "class-not-in-report", "instr_pct": "", "line_pct": ""}
        if len(names) >= 1:
            cc = merge([jac[n]["counters"] for n in names])
            row["instr_pct"], row["line_pct"] = pct(cc, "INSTRUCTION"), pct(cc, "LINE")
            row["status"] = "executed" if cc.get("INSTRUCTION", (0, 0))[1] > 0 else "not-executed"
        rows.append(row)
    rows.sort(key=lambda r: (r["module"], r["path"] or "", r["method"] or ""))
    return rows


def write_csv(rows, path):
    cols = ["module", "class", "method", "path", "java", "classification", "client", "status", "instr_pct", "line_pct"]
    with open(path, "w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, cols)
        w.writeheader()
        w.writerows(rows)


def write_md(rows, path, source):
    total = len(rows)
    executed = sum(1 for r in rows if r["status"] == "executed")
    out = ["# External-contract coverage of the reference", "",
           "Source: `%s`; endpoints: contract/endpoints.yaml. \"Executed\" = at least one instruction of the handler method ran." % source, "",
           "**%d of %d endpoints executed (%.1f %%)**" % (executed, total, 100.0 * executed / total if total else 0), "",
           "| module | endpoints | executed | not executed | not in report |", "|---|---:|---:|---:|---:|"]
    mods = defaultdict(lambda: [0, 0, 0, 0])
    for r in rows:
        m = mods[r["module"]]
        m[0] += 1
        m[1] += r["status"] == "executed"
        m[2] += r["status"] == "not-executed"
        m[3] += r["status"].endswith("not-in-report")
    for k in sorted(mods):
        out.append("| %s | %d | %d | %d | %d |" % ((k,) + tuple(mods[k])))
    out += ["", "## Not executed or not in the report", "", "| module | method | path | handler | status |", "|---|---|---|---|---|"]
    for r in rows:
        if r["status"] != "executed":
            out.append("| %s | %s | `%s` | %s.%s | %s |" % (r["module"], r["method"], r["path"], r["class"], r["java"], r["status"]))
    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(out) + "\n")


def main(argv):
    here = os.path.dirname(os.path.abspath(__file__))
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--xml", required=True, help="JaCoCo XML report (jacoco-report.sh creates it)")
    ap.add_argument("--endpoints", default=os.path.join(here, "..", "contract", "endpoints.yaml"))
    ap.add_argument("--classification", action="append", help="classification(s) to keep (default: external); 'all' keeps every row")
    ap.add_argument("--out-md")
    ap.add_argument("--out-csv")
    a = ap.parse_args(argv)
    wanted = set(a.classification or ["external"])
    if "all" in wanted:
        wanted = None
    classes, servlets = parse_endpoints(a.endpoints)
    jac = load_jacoco(a.xml)
    rows = build_rows(classes, servlets, jac, wanted)
    if a.out_csv:
        write_csv(rows, a.out_csv)
    if a.out_md:
        write_md(rows, a.out_md, os.path.basename(a.xml))
    ex = sum(1 for r in rows if r["status"] == "executed")
    print("%d endpoints (%s), %d executed, %d not executed, %d not in report"
          % (len(rows), ",".join(sorted(wanted)) if wanted else "all", ex,
             sum(1 for r in rows if r["status"] == "not-executed"), sum(1 for r in rows if r["status"].endswith("not-in-report"))))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
