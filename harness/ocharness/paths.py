"""Tiny JSON path language used by captures, conditions, ignore/sort rules.

  a.b[0].c     object keys and list indexes
  a.*.c        any key / any list element at that level  ([*] is the same)
  **.c         any depth (zero or more levels), only in ignore / sort / drop patterns
"""
import re

_TOKEN = re.compile(r"\[(\d+|\*)\]|([^.\[\]]+)")


def parse(path):
    segs = []
    for m in _TOKEN.finditer(path):
        if m.group(1) is not None:
            segs.append("*" if m.group(1) == "*" else int(m.group(1)))
        else:
            segs.append(m.group(2))
    return segs


def _children(node):
    if isinstance(node, dict):
        return [(k, v) for k, v in node.items()]
    if isinstance(node, list):
        return [(i, v) for i, v in enumerate(node)]
    return []


def walk(node, segs, trail=()):
    """Yield (parent, key, value, trail) for every node matched by segs."""
    if not segs:
        return
    head, rest = segs[0], segs[1:]
    if head == "**":
        # zero levels
        if rest:
            yield from walk(node, rest, trail)
        for k, v in _children(node):
            yield from walk(v, segs, trail + (k,))
            if not rest:
                yield (node, k, v, trail + (k,))
        return
    if head == "*":
        for k, v in _children(node):
            if rest:
                yield from walk(v, rest, trail + (k,))
            else:
                yield (node, k, v, trail + (k,))
        return
    if isinstance(node, dict) and head in node:
        v = node[head]
    elif isinstance(node, list) and isinstance(head, int) and head < len(node):
        v = node[head]
    else:
        return
    if rest:
        yield from walk(v, rest, trail + (head,))
    else:
        yield (node, head, v, trail + (head,))


def get(node, path, default=None):
    for _, _, v, _ in walk(node, parse(path)):
        return v
    return default


def exists(node, path):
    return any(True for _ in walk(node, parse(path)))


def fmt(trail):
    out = ""
    for k in trail:
        out += "[%d]" % k if isinstance(k, int) else ("." if out else "") + str(k)
    return out or "$"
