#!/usr/bin/env python3
"""Turn the JaCoCo contract reduction (reference/scripts/jacoco-report.sh) into the prioritised list of uncovered external-contract code (task P0-6).

Usage: python3 -I tools/uncovered-report.py [--jacoco ../reference/work/jacoco] [--out corpus/COVERAGE.md] [--run-info "text"]
Reads contract-coverage.csv (per endpoint handler) and report.csv (per class, whole reference) from the JaCoCo directory and writes:
  1. totals and per-module/per-client numbers for the external endpoints,
  2. every external endpoint whose handler did not run, grouped by (module, class) and ranked by a priority (client weight x read/write x size of the handler),
  3. partially covered handlers (< 50 % of the instructions) of external endpoints,
  4. the service/implementation classes below the handlers of the external-contract modules with the most missed instructions (what the handlers call but no scenario reached).
Priority (higher = write the scenario first): admin-ui / external-api-client / player / capture agents first, then ingest, then the rest; reads before writes inside a class; bigger handlers first.
"""
import argparse
import csv
import os
import re
import sys
from collections import defaultdict

HERE = os.path.dirname(os.path.abspath(__file__))
CLIENT_WEIGHT = [("admin-ui", 5), ("external-api-client", 5), ("player", 4), ("capture", 4), ("ingest", 4), ("tobira", 3), ("lti", 2), ("studio", 3), ("editor", 3)]


# Why the corpus does not cover an endpoint (checked against the reference; keyed by module, optionally by a path fragment). Shown in section 2.
REASONS = [
    ("usertracking-impl", "", "Plugin opencast-plugin-usertracking is disabled in the reference distribution ('Skipping disabled plugin' in the log); every path answers 404."),
    ("transcription-service-ibm-watson-impl", "", "Transcription plugin is not active in the reference; 404."),
    ("external-api", "lifecyclemanagement", "The lifecycle management service is not active in the reference; every path answers 404."),
    ("adopter-registration-impl", "", "Talks to the external adopter-registration server; the corpus makes no outbound calls (the GET calls that stay local are covered)."),
    ("editor-service-remote", "", "Remote proxy: registered only on nodes without the local editor service (ADR-0006); the allinone reference runs the local implementation (same paths are covered through editor-service)."),
    ("series-service-remote", "", "Remote proxy: registered only on nodes without the local series service; the local paths are covered through series-service-impl."),
    ("lti", "", "Needs a signed LTI launch session (OAuth, ROLE_OAUTH_USER); not drivable with basic auth. The unauthenticated GET calls are covered."),
    ("lti-service-impl", "", "Needs an LTI session; the calls without a session (400/500) are covered."),
    ("graphql", "", "The graphql module is not active in the reference distribution (/graphql/schema.json answers 404)."),
    ("working-file-repository-service-impl", "/files/collection", "Needs a populated collection; the collections that exist ('composer', ...) are transient and node-to-node."),
    ("working-file-repository-service-impl", "/files/list", "Same: collection listing, node-to-node."),
    ("asset-manager-impl", "/assets/assets", "Exercised (asset downloads answer 200 in workflow-publish-engage-oaipmh) but JaCoCo books the inherited method under the abstract base class: reporting gap, not a coverage gap."),
    ("serviceregistry", "sanitize", "POST /services/sanitize answered 404 before reaching the handler in the reference (see serviceregistry-and-tobira-admin); needs a registered service to sanitize."),
    ("urlsigning-service-impl", "/signing/sign", "GET /signing/sign answers 500 (NullPointerException) without a configured signing key; the accept check is covered."),
    ("admin-service", "/theme", "DELETE answers 404 before reaching the handler (series-admin-lifecycle, 'theme-delete'): to be investigated (routing / access rule?)."),
    ("admin-service", "/tobira/", "Tobira is not configured in the reference (503 / 500)."),
    ("admin-service", "/users/self", "PUT /admin-ng/users/self answers 403 or 200 depending on start-up provisioning (admin as database user); left out of the corpus."),
    ("runtime-info-ui", "", "Root-level /img /scripts /styles resources of the welcome page; reached only via the welcome page, which is not part of the distribution."),
]


def reason(module, path):
    for m, frag, text in REASONS:
        if m == module and frag in path:
            return text
    return ""


def weight(client):
    return max([w for k, w in CLIENT_WEIGHT if k in (client or "")] or [1])


def module_packages(endpoints_yaml):
    """module -> set of package prefixes (parent of the endpoint package) taken from the 'file:' paths of the inventory."""
    pk, cur = defaultdict(set), None
    for line in open(endpoints_yaml, encoding="utf-8"):
        m = re.match(r'^\s{2}- module: "([^"]*)"', line)
        if m:
            cur = m.group(1)
            continue
        m = re.match(r'^\s{4}file: "modules/[^/]+/src/main/java/(.+)/[^/]+\.java"', line)
        if m and cur:
            parts = m.group(1).split("/")
            # org/opencastproject/adminui/endpoint -> org.opencastproject.adminui ; keep at least 3 segments
            pk[cur].add(".".join(parts[:max(3, len(parts) - 1)] if len(parts) > 3 and parts[-1] in ("endpoint", "rest", "impl", "api") else parts))
    return pk


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--jacoco", default=os.path.join(HERE, "..", "..", "reference", "work", "jacoco"))
    ap.add_argument("--endpoints", default=os.path.join(HERE, "..", "..", "contract", "endpoints.yaml"))
    ap.add_argument("--out", default=os.path.join(HERE, "..", "corpus", "COVERAGE.md"))
    ap.add_argument("--run-info", default="")
    a = ap.parse_args()

    rows = list(csv.DictReader(open(os.path.join(a.jacoco, "contract-coverage.csv"), encoding="utf-8")))
    ext = [r for r in rows if r["classification"] == "external"]
    done = [r for r in ext if r["status"] == "executed"]
    miss = [r for r in ext if r["status"] != "executed"]
    cls = list(csv.DictReader(open(os.path.join(a.jacoco, "report.csv"), encoding="utf-8")))
    tot_i = sum(int(c["INSTRUCTION_MISSED"]) + int(c["INSTRUCTION_COVERED"]) for c in cls)
    cov_i = sum(int(c["INSTRUCTION_COVERED"]) for c in cls)
    tot_l = sum(int(c["LINE_MISSED"]) + int(c["LINE_COVERED"]) for c in cls)
    cov_l = sum(int(c["LINE_COVERED"]) for c in cls)

    out = ["# Corpus v0: coverage of the external contract (reference under JaCoCo)", "",
           "Generated by `tools/uncovered-report.py` from `reference/work/jacoco` (`reference/scripts/jacoco-report.sh`). %s" % a.run_info, "",
           "**Handlers of external endpoints executed: %d of %d (%.1f %%).** Whole reference (all `org.opencastproject.*` classes, incl. internal services): %.1f %% of instructions, %.1f %% of lines."
           % (len(done), len(ext), 100.0 * len(done) / max(1, len(ext)), 100.0 * cov_i / max(1, tot_i), 100.0 * cov_l / max(1, tot_l)), "",
           "\"Executed\" = at least one instruction of the handler method ran. Servlets are reported at class level. Statuses: `not-executed`, `method-not-in-report` and `class-not-in-report` (the class has no JaCoCo data: not loaded, i.e. its service was never called, or its jar is not instrumented). "
           "Handlers are not the whole story: the services behind them are listed in section 4.", ""]

    by_mod = defaultdict(lambda: [0, 0])
    for r in ext:
        by_mod[r["module"]][0] += 1
        by_mod[r["module"]][1] += r["status"] == "executed"
    out += ["## 1. External endpoints by module", "", "| Module | Endpoints | Executed | Not executed |", "|---|---:|---:|---:|"]
    for m, (n, d) in sorted(by_mod.items(), key=lambda kv: (kv[1][1] - kv[1][0], kv[0])):
        out.append("| %s | %d | %d | %d |" % (m, n, d, n - d))
    by_client = defaultdict(lambda: [0, 0])
    for r in ext:
        by_client[r["client"] or "?"][0] += 1
        by_client[r["client"] or "?"][1] += r["status"] == "executed"
    out += ["", "By client:", "", "| Client | Endpoints | Executed |", "|---|---:|---:|"]
    for c, (n, d) in sorted(by_client.items(), key=lambda kv: -kv[1][0]):
        out.append("| %s | %d | %d |" % (c, n, d))

    # 2 prioritised not-executed
    def prio(r):
        reading = 1 if r["method"] in ("", "GET") and r["path"] else 0
        return (-weight(r["client"]), -reading, r["module"], r["class"], r["path"])

    groups = defaultdict(list)
    for r in miss:
        groups[(r["module"], r["class"], r["client"])].append(r)
    ranked = sorted(groups.items(), key=lambda kv: (-weight(kv[0][2]) * len(kv[1]), kv[0]))
    out += ["", "## 2. Uncovered external endpoints, prioritised (follow-up scenarios)", "",
            "Ranked by client weight x number of uncovered handlers of the class (a scenario that creates and uses one entity usually covers the whole class). "
            "The last column says why the corpus did not reach it; a blank means it is simply not written yet.", ""]
    for i, ((module, klass, client), rs) in enumerate(ranked, 1):
        out.append("### %d. %s / %s  (%d uncovered; client: %s)" % (i, module, klass, len(rs), client or "?"))
        out.append("")
        out.append("| Path | Handler | Status | Why not covered |")
        out.append("|---|---|---|---|")
        for r in sorted(rs, key=lambda r: (r["path"], r["java"])):
            out.append("| `%s` | %s | %s | %s |" % (r["path"], r["java"], r["status"], reason(r["module"], r["path"])))
        out.append("")

    part = [r for r in done if float(r["instr_pct"] or 0) < 50]
    out += ["## 3. Executed handlers with less than 50 % of their instructions covered", "",
            "Mostly error and option branches; each needs an additional request shape (a parameter, a role, a failure).", "", "| Module | Class | Path | Handler | Instr % | Line % |", "|---|---|---|---|---:|---:|"]
    for r in sorted(part, key=lambda r: (float(r["instr_pct"] or 0), r["module"], r["path"])):
        out.append("| %s | %s | `%s` | %s | %s | %s |" % (r["module"], r["class"], r["path"], r["java"], r["instr_pct"], r["line_pct"]))

    pk = module_packages(a.endpoints)
    mods = sorted({r["module"] for r in ext})
    out += ["", "## 4. Code below the handlers: classes with the most missed instructions in the external-contract modules", "",
            "Module -> package prefix is derived from the endpoint classes (`contract/endpoints.yaml`); services in other modules that the handlers call (workflow, asset manager, search index, scheduler, ...) "
            "are included through their own endpoint modules only where those expose external endpoints. Full per-class numbers: `reference/work/jacoco/report.csv`.", ""]
    for m in mods:
        prefixes = pk.get(m)
        if not prefixes:
            continue
        sel = [c for c in cls if any(c["PACKAGE"] == p or c["PACKAGE"].startswith(p + ".") for p in prefixes)]
        if not sel:
            continue
        mi = sum(int(c["INSTRUCTION_MISSED"]) for c in sel)
        ci = sum(int(c["INSTRUCTION_COVERED"]) for c in sel)
        out.append("**%s** (`%s`): %.1f %% of %d instructions covered" % (m, "`, `".join(sorted(prefixes)), 100.0 * ci / max(1, mi + ci), mi + ci))
        out.append("")
        out.append("| Class | Missed | Covered |")
        out.append("|---|---:|---:|")
        for c in sorted(sel, key=lambda c: -int(c["INSTRUCTION_MISSED"]))[:8]:
            if int(c["INSTRUCTION_MISSED"]) == 0:
                break
            out.append("| %s.%s | %s | %s |" % (c["PACKAGE"], c["CLASS"], c["INSTRUCTION_MISSED"], c["INSTRUCTION_COVERED"]))
        out.append("")
    os.makedirs(os.path.dirname(os.path.abspath(a.out)), exist_ok=True)
    with open(a.out, "w", encoding="utf-8") as f:
        f.write("\n".join(out) + "\n")
    print("wrote %s: %d/%d external handlers executed" % (a.out, len(done), len(ext)))


if __name__ == "__main__":
    main()
