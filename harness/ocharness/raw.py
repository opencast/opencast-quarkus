"""Raw run dumps: keep the unnormalised responses of a run so that normaliser rules can be changed and applied again without running the reference again.

  oc-harness record|replay|run ... --save-raw DIR          writes DIR/<scenario>.raw.json
  oc-harness renorm DIR [--golden-dir G]                    regenerate the golden files from raw dumps (after a rule change)
  oc-harness rediff DIR_A DIR_B                             normalise two raw dumps with the current rules and diff them (determinism check of two runs)
Raw dumps contain response bodies (no credentials, no request data); they live under harness/work or reports and are not committed.
"""
import base64
import json
import os

from . import httpclient, runner


def save(run, directory):
    os.makedirs(directory, exist_ok=True)
    doc = {"scenario": run.scenario["name"], "target": run.target.base_url, "aliases": list(run.target.aliases), "ids": run.ids,
           "steps": [{"id": s["id"], "observe": s["observe"], "status": s["resp"].status, "headers": [list(h) for h in s["resp"].headers],
                      "body": base64.b64encode(s["resp"].body).decode("ascii")} for s in run.steps]}
    with open(os.path.join(directory, run.scenario["name"] + ".raw.json"), "w", encoding="utf-8") as f:
        json.dump(doc, f)


def load(path, sc):
    with open(path, encoding="utf-8") as f:
        doc = json.load(f)
    run = runner.Run(sc, runner.Target(doc["target"], None, aliases=doc["aliases"]))
    run.ids = dict(doc["ids"])
    for s in doc["steps"]:
        resp = httpclient.Response(s["status"], [tuple(h) for h in s["headers"]], base64.b64decode(s["body"]), 0.0)
        run.steps.append({"id": s["id"], "observe": s["observe"], "resp": resp})
    return run
