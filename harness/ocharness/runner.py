"""L2 HTTP runner: executes a scenario against any base URL and returns raw step results."""
import os
import time

from . import fixtures, httpclient, normalize, scenario


class StepFailure(Exception):
    pass


class Target:
    def __init__(self, base_url, auth=None, label=None, aliases=()):
        self.base_url, self.auth, self.label, self.aliases = base_url.rstrip("/"), auth, label or base_url, aliases


class Run:
    """Result of one scenario against one target (raw, not yet normalised)."""

    def __init__(self, sc, target):
        self.scenario, self.target = sc, target
        self.steps = []          # dicts: id, observe(spec or None), resp (Response)
        self.ids = {}            # raw value -> name
        self.error = None        # (step id, message)
        self.log = []


def execute(sc, target, overrides=None, log=None, poll_scale=1.0):
    run = Run(sc, target)
    say = log or (lambda s: None)
    values, id_names = scenario.initial_vars(sc, overrides)
    values.setdefault("base_url", target.base_url)    # built-in variable: lets a scenario hand the system its own URL (ingest by URL); normalised back to <base>
    for name, v in id_names.items():
        run.ids[v] = name
    fx = {}
    for name, spec in sc.get("fixtures", {}).items():
        fx[name] = fixtures.generate(spec)
    corpus_dir = os.path.dirname(sc["_path"])

    def resolve_file(part):
        if "fixture" in part:
            return fx[part["fixture"]]
        return os.path.join(corpus_dir, part["file"])

    for st in sc["steps"]:
        try:
            req = scenario.subst(st["request"], values)
            ctype, body = httpclient.build_body(req, resolve_file)
            say("  [%s] %s %s" % (st["id"], req["method"], req["path"]))
            resp = _send(target, req, ctype, body)
            if "poll" in st:
                resp = _poll(target, req, ctype, body, scenario.subst(st["poll"], values), resp, say, poll_scale)
            parsed = scenario.parse_body(resp)
            expect = st.get("expect", {}).get("status", "2xx")
            if not scenario.status_matches(expect, resp.status):
                raise StepFailure("expected status %s, got %s: %s" % (expect, resp.status, resp.body[:300].decode("utf-8", "replace")))
            for name, spec in st.get("capture", {}).items():
                v = scenario.extract(spec, resp, parsed)
                if v is None:
                    if spec.get("optional"):
                        continue
                    raise StepFailure("capture %r found nothing" % name)
                values[name] = v
                if spec.get("kind") == "id":
                    run.ids[str(v)] = name
            run.steps.append({"id": st["id"], "observe": st.get("observe"), "resp": resp})
        except (StepFailure, scenario.ScenarioError, OSError, RuntimeError, ValueError) as e:
            run.error = (st["id"], "%s: %s" % (type(e).__name__, e))
            break
    return run


def _send(target, req, ctype, body):
    return httpclient.send(target.base_url, req["method"], req["path"], req.get("query"), req.get("headers"), ctype, body, target.auth)


def _poll(target, req, ctype, body, poll, resp, say, scale):
    deadline = time.time() + poll.get("timeout_s", 300) * scale
    interval = poll.get("interval_s", 3)
    n = 0
    while True:
        parsed = scenario.parse_body(resp)
        if "fail_if" in poll and scenario.condition_holds(poll["fail_if"], resp, parsed):
            raise StepFailure("poll fail_if met: %s -> %s" % (poll["fail_if"], resp.body[:300].decode("utf-8", "replace")))
        if scenario.condition_holds(poll["until"], resp, parsed):
            return resp
        if time.time() > deadline:
            raise StepFailure("poll timeout after %d requests; last status %s" % (n + 1, resp.status))
        n += 1
        if n % 5 == 0:
            say("    ... still waiting (%d polls)" % n)
        time.sleep(interval)
        resp = _send(target, req, ctype, body)



def observations(run, rules):
    """Normalise a Run into the comparable observation list."""
    norm = normalize.Normalizer(rules, [run.target.base_url] + list(run.target.aliases), ids=run.ids)
    out = []
    for s in run.steps:
        spec = s["observe"]
        if not spec:
            continue
        spec = {} if spec is True else spec
        resp = s["resp"]
        obs = {"step": s["id"], "status": resp.status}
        want = [h.lower() for h in spec.get("headers", [])]
        hdrs = {}
        for k, v in resp.headers:
            if k.lower() in want:
                hdrs[k.lower()] = norm.string(v, field="$header")
        if hdrs:
            obs["headers"] = hdrs
        if spec.get("body", "auto") != "none":
            kind = spec.get("body", "auto")
            if kind == "auto":
                kind = normalize.sniff(resp.header("Content-Type"), resp.body)
            bk, bv = norm.body(kind, resp.body)
            if bk == "json" and spec.get("select"):
                from . import paths
                bv = {p: norm.json_value(paths.get(_load(resp), p)) for p in spec["select"]}
            elif bk == "json" and spec.get("ignore"):
                import copy
                from . import paths
                raw = copy.deepcopy(_load(resp))
                for p in spec["ignore"]:
                    normalize._drop(raw, p)
                bv = norm.json_value(raw)
            obs["body_kind"] = bk
            if bv is not None:
                obs["body"] = bv
        out.append(obs)
    return out


def _load(resp):
    import json
    return json.loads(resp.body.decode("utf-8"))
