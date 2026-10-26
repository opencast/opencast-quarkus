"""Per-scenario results and the readable report (text on stdout, optional markdown / json files)."""
import json
import os

from . import diff as difflib_


class Result:
    def __init__(self, name, status, diffs=None, error=None, detail=None):
        self.name, self.status, self.diffs, self.error, self.detail = name, status, diffs or [], error, detail or ""


def text(results, title):
    lines = [title, "=" * len(title)]
    for r in results:
        lines.append("%-6s %s%s" % (r.status.upper(), r.name, ("  (%s)" % r.detail) if r.detail else ""))
        if r.error:
            lines.append("    error in step [%s]: %s" % r.error)
        if r.diffs:
            lines.append("    %d difference(s):" % len(r.diffs))
            lines.extend(difflib_.render(r.diffs))
    n = {s: sum(1 for r in results if r.status == s) for s in ("pass", "diff", "error")}
    lines.append("")
    lines.append("summary: %d pass, %d diff, %d error (of %d)" % (n["pass"], n["diff"], n["error"], len(results)))
    return "\n".join(lines)


def markdown(results, title):
    out = ["# " + title, "", "| scenario | result | differences |", "|---|---|---|"]
    for r in results:
        out.append("| %s | %s | %d |" % (r.name, r.status, len(r.diffs)))
    for r in results:
        if r.status == "pass":
            continue
        out += ["", "## %s (%s)" % (r.name, r.status), ""]
        if r.error:
            out.append("Error in step `%s`: %s" % r.error)
        if r.diffs:
            out += ["```diff"] + [l[4:] for l in difflib_.render(r.diffs)] + ["```"]
    return "\n".join(out) + "\n"


def write(results, title, md=None, js=None):
    for path, content in ((md, lambda: markdown(results, title)),
                          (js, lambda: json.dumps([r.__dict__ for r in results], indent=2, default=str))):
        if path:
            os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
            with open(path, "w", encoding="utf-8") as f:
                f.write(content())
