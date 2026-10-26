"""Command line: oc-harness {run|record|replay|compare|l1-compare|list} ..."""
import argparse
import glob
import json
import os
import re
import sys
import time

from . import __version__, diff as diffmod, golden_l1, normalize, raw, report, runner, scenario

ROOT = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
CORPUS = os.path.join(ROOT, "corpus")
GOLDEN_L2 = os.path.join(ROOT, "golden", "l2")
REFERENCE_ENV = os.path.join(ROOT, "..", "reference", "versions.env")


def main(argv):
    ap = argparse.ArgumentParser(prog="oc-harness", description=__doc__)
    sub = ap.add_subparsers(dest="cmd", required=True)

    def common(p, two=False):
        p.add_argument("scenarios", nargs="+", help="scenario files or directories (default corpus: %s)" % CORPUS)
        p.add_argument("--set", action="append", default=[], metavar="VAR=VALUE", help="override a scenario variable (deliberate change)")
        p.add_argument("--report-md", help="write a markdown report")
        p.add_argument("--report-json", help="write a json report")
        p.add_argument("--timeout-scale", type=float, default=1.0)
        p.add_argument("--save-raw", metavar="DIR", help="also store the unnormalised responses (see ocharness/raw.py): rules can be changed and applied again with renorm / rediff")
        p.add_argument("-q", "--quiet", action="store_true")

    def target(p, prefix="", required=True):
        p.add_argument("--%starget" % prefix, default=os.environ.get("OC_URL", "http://localhost:8080") if not prefix else None,
                       help="base URL (env OC_URL)")
        p.add_argument("--%sauth" % prefix, default=os.environ.get("OC_AUTH", "admin:opencast") if not prefix else None,
                       help="user:password for basic auth (env OC_AUTH)")
        p.add_argument("--%sno-auth" % prefix, action="store_true", help="send no credentials (new system, ADR-0008)")
        p.add_argument("--%salias" % prefix, action="append", default=[], help="extra host[:port] or URL to normalise to <base>/<host>")

    p = sub.add_parser("run", help="run against one target and print the normalised observations")
    common(p); target(p)
    p = sub.add_parser("record", help="run against the reference and store the normalised result as the L2 golden file")
    common(p); target(p); p.add_argument("--golden-dir", default=GOLDEN_L2)
    p = sub.add_parser("replay", help="run against a target and diff with the recorded golden file")
    common(p); target(p); p.add_argument("--golden-dir", default=GOLDEN_L2)
    p = sub.add_parser("compare", help="run against two live targets and diff them")
    common(p); target(p); target(p, "other-")
    p = sub.add_parser("l1-compare", help="diff two L1 golden-format files (recorded vs produced by the new module)")
    p.add_argument("expected"); p.add_argument("actual"); p.add_argument("--report-md")
    p = sub.add_parser("renorm", help="regenerate golden files from raw dumps with the current normaliser rules")
    p.add_argument("raw_dir"); p.add_argument("--golden-dir", default=GOLDEN_L2); p.add_argument("--corpus", default=CORPUS)
    p = sub.add_parser("rediff", help="normalise two raw dump directories with the current rules and diff them scenario by scenario")
    p.add_argument("raw_a"); p.add_argument("raw_b"); p.add_argument("--corpus", default=CORPUS); p.add_argument("--report-md")
    p = sub.add_parser("list", help="list scenarios")
    p.add_argument("dir", nargs="?", default=CORPUS)
    a = ap.parse_args(argv)

    if a.cmd == "list":
        for f in discover([a.dir]):
            sc = scenario.load(f)
            print("%-32s %s" % (sc["name"], sc.get("description", "")))
        return 0
    if a.cmd in ("renorm", "rediff"):
        return offline(a)
    if a.cmd == "l1-compare":
        rules = normalize.load_rules()
        try:
            diffs = golden_l1.compare(a.expected, a.actual, rules)
        except golden_l1.GoldenError as e:
            print("error: %s" % e, file=sys.stderr)
            return 2
        r = report.Result(os.path.basename(a.expected), "diff" if diffs else "pass", diffs)
        print(report.text([r], "L1 comparison"))
        if a.report_md:
            report.write([r], "L1 comparison", md=a.report_md)
        return 1 if diffs else 0

    overrides = dict(kv.split("=", 1) for kv in a.set)
    say = (lambda s: None) if a.quiet else (lambda s: print(s, file=sys.stderr))
    results, rc = [], 0
    files = discover(a.scenarios)
    if not files:
        print("no scenarios found", file=sys.stderr)
        return 2
    for f in files:
        try:
            sc = scenario.load(f)
        except (scenario.ScenarioError, ValueError) as e:
            results.append(report.Result(os.path.basename(f), "error", error=("-", str(e))))
            continue
        rules = normalize.load_rules(sc.get("normalize"))
        say("scenario %s" % sc["name"])
        if a.cmd == "compare":
            tgt1, tgt2 = mk(a, ""), mk(a, "other_")
            r1, r2 = runner.execute(sc, tgt1, overrides, say, a.timeout_scale), runner.execute(sc, tgt2, overrides, say, a.timeout_scale)
            if r1.error or r2.error:
                results.append(report.Result(sc["name"], "error", error=r1.error or r2.error,
                                             detail="base" if r1.error else "other"))
                continue
            d = diffmod.diff_observations(runner.observations(r1, rules), runner.observations(r2, rules))
            results.append(report.Result(sc["name"], "diff" if d else "pass", d, detail="base vs other"))
            continue
        tgt = mk(a, "")
        run = runner.execute(sc, tgt, overrides, say, a.timeout_scale)
        if run.error:
            results.append(report.Result(sc["name"], "error", error=run.error))
            continue
        if getattr(a, "save_raw", None):
            raw.save(run, a.save_raw)
        obs = runner.observations(run, rules)
        gpath = os.path.join(getattr(a, "golden_dir", GOLDEN_L2), sc["name"] + ".json")
        if a.cmd == "run":
            print(json.dumps(obs, indent=2, ensure_ascii=False))
            results.append(report.Result(sc["name"], "pass"))
        elif a.cmd == "record":
            if overrides:
                print("refusing to record with --set overrides", file=sys.stderr)
                return 2
            os.makedirs(os.path.dirname(gpath), exist_ok=True)
            with open(gpath, "w", encoding="utf-8") as fh:
                json.dump(golden_doc(sc, tgt, obs), fh, indent=2, ensure_ascii=False)
                fh.write("\n")
            results.append(report.Result(sc["name"], "pass", detail="recorded %s" % os.path.relpath(gpath, ROOT)))
        else:   # replay
            if not os.path.exists(gpath):
                results.append(report.Result(sc["name"], "error", error=("-", "no golden file %s (run record first)" % gpath)))
                continue
            with open(gpath, encoding="utf-8") as fh:
                exp = json.load(fh)
            d = diffmod.diff_observations(exp["observations"], obs)
            results.append(report.Result(sc["name"], "diff" if d else "pass", d))
    if a.cmd == "run" and any(r.status == "error" for r in results):
        print(report.text(results, "oc-harness run"), file=sys.stderr)
    if a.cmd != "run":
        title = "oc-harness %s" % a.cmd
        print(report.text(results, title))
        report.write(results, title, a.report_md, a.report_json)
    return 0 if all(r.status == "pass" for r in results) else (2 if any(r.status == "error" for r in results) else 1)


def mk(a, prefix):
    g = lambda k: getattr(a, prefix + k)
    auth = None if g("no_auth") else g("auth")
    aliases = list(g("alias"))
    m = re.match(r"https?://(localhost|127\.0\.0\.1)(:\d+)?(/|$)", g("target"))
    if m:   # a system reached as 127.0.0.1 usually calls itself localhost (server.url) and vice versa: both are the same host
        aliases += ["localhost%s" % (m.group(2) or ""), "127.0.0.1%s" % (m.group(2) or "")]
    return runner.Target(g("target"), auth, aliases=aliases)


def discover(args):
    out = []
    for p in args:
        if os.path.isdir(p):
            out += sorted(glob.glob(os.path.join(p, "**", "*.json"), recursive=True))   # corpus/<area>/<name>.json
        else:
            out.append(p)
    return out


def golden_doc(sc, tgt, obs):
    ref = {}
    if os.path.exists(REFERENCE_ENV):
        for line in open(REFERENCE_ENV, encoding="utf-8"):
            if line.startswith("OC_COMMIT="):
                ref["opencast_commit"] = line.strip().split("=", 1)[1]
    return {"schema": 1, "level": "L2", "scenario": sc["name"], "harness": __version__,
            "recorded_from": dict(ref, note="reference/ (ADR-0009); base URL and credentials are not recorded"),
            "observations": obs}


def offline(a):
    """renorm / rediff: work on raw dumps only, no system needed."""
    byname = {}
    for f in discover([a.corpus]):
        sc = scenario.load(f)
        byname[sc["name"]] = sc
    results, rc = [], 0
    dirs = [a.raw_dir] if a.cmd == "renorm" else [a.raw_a, a.raw_b]
    names = sorted(n[:-len(".raw.json")] for n in os.listdir(dirs[0]) if n.endswith(".raw.json"))
    for name in names:
        sc = byname.get(name)
        if not sc or not all(os.path.exists(os.path.join(d, name + ".raw.json")) for d in dirs):
            results.append(report.Result(name, "error", error=("-", "scenario or raw dump missing")))
            continue
        rules = normalize.load_rules(sc.get("normalize"))
        runs = [raw.load(os.path.join(d, name + ".raw.json"), sc) for d in dirs]
        obs = [runner.observations(r, rules) for r in runs]
        if a.cmd == "renorm":
            gpath = os.path.join(a.golden_dir, name + ".json")
            os.makedirs(a.golden_dir, exist_ok=True)
            with open(gpath, "w", encoding="utf-8") as fh:
                json.dump(golden_doc(sc, runs[0].target, obs[0]), fh, indent=2, ensure_ascii=False)
                fh.write("\n")
            results.append(report.Result(name, "pass", detail="written %s" % os.path.relpath(gpath, ROOT)))
        else:
            d = diffmod.diff_observations(obs[0], obs[1])
            results.append(report.Result(name, "diff" if d else "pass", d))
    print(report.text(results, "oc-harness " + a.cmd))
    if getattr(a, "report_md", None):
        report.write(results, "oc-harness " + a.cmd, a.report_md, None)
    return 0 if all(r.status == "pass" for r in results) else (2 if any(r.status == "error" for r in results) else 1)
