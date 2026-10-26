#!/usr/bin/env python3
"""Run scenarios (by name) with `oc-harness run` and print one line per observed step: status, body kind, first chars of the body."""
import glob, json, subprocess, sys, os
os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
for n in sys.argv[1:]:
    f = glob.glob("corpus/*/%s.json" % n)[0]
    p = subprocess.run(["./oc-harness", "run", f, "-q"], capture_output=True, text=True)
    if p.returncode:
        print(p.stderr[-600:]); continue
    for o in json.loads(p.stdout):
        b = o.get("body")
        b = json.dumps(b) if not isinstance(b, str) else b
        print("%-28s %s %-6s %s" % (o["step"], o["status"], o.get("body_kind"), (b or "")[:int(os.environ.get("W", "110"))]))
