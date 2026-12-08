#!/usr/bin/env python3
"""Generate contract/access-matrix.yaml from Opencast's Spring Security configuration.

Usage: python3 -I tools/make-access-matrix.py [access-matrix.yaml]   (reads old-opencast/, see tools/fetch-opencast.sh)

Reads <opencast>/etc/security/mh_default_org.xml and writes every <sec:intercept-url> in document order (first match
wins in Spring Security, so `order` is significant). Nothing is enforced (ADR-0008). The output is deterministic, so
re-running produces an identical file. Also prints rule counts (XML vs. YAML) and oddities for human spot checks;
the same oddities are listed in the YAML header.

Rule fields: order, line (in the XML), section (nearest preceding XML comment), pattern (Ant style), method (omitted =
all methods), access (original expression), roles (list), mode: permit-all | any-role | all-roles | unparsed.
"""
import json, os, re, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import oldopencast
root = oldopencast.path()
out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'contract', 'access-matrix.yaml')
src = os.path.join(root, 'etc', 'security', 'mh_default_org.xml')


def parse_xml(path):
    """Return (intercept-url attribute dicts in document order, <http> attribute dicts that hold no rules)."""
    from xml.parsers import expat
    p = expat.ParserCreate(namespace_separator=' ')
    st = {'comment': '', 'urls': [], 'http': []}

    def start(tag, attrs):
        if tag == SEC_NS + ' intercept-url':
            d = dict(attrs)
            d['_line'], d['_section'] = p.CurrentLineNumber, st['comment']
            st['urls'].append(d)
            st['http'][-1][1] += 1
        elif tag == SEC_NS + ' http':
            st['http'].append([dict(attrs), 0])

    def comment(text):
        st['comment'] = ' '.join(text.split())

    p.StartElementHandler, p.CommentHandler = start, comment
    with open(path, 'rb') as f:
        p.ParseFile(f)
    return st['urls'], [h for h, n in st['http'] if n == 0], [h for h, n in st['http'] if n > 0]


SEC_NS = 'http://www.springframework.org/schema/security'
rules_xml, other_http, rule_http = parse_xml(src)

# Section = last comment seen; keep only the first line of consecutive comment blocks as title.
def parse_access(expr):
    e = expr.strip()
    if e == 'permitAll':
        return 'permit-all', []
    if e == 'denyAll':
        return 'deny-all', []
    m = re.fullmatch(r"hasRole\(\s*'([^']+)'\s*\)", e)
    if m:
        return 'any-role', [m.group(1)]
    m = re.fullmatch(r"hasAnyRole\(\s*('[^']+'(?:\s*,\s*'[^']+')*)\s*\)", e)
    if m:
        return 'any-role', re.findall(r"'([^']+)'", m.group(1))
    return 'unparsed', []


rules = []
for i, el in enumerate(rules_xml):
    mode, roles = parse_access(el['access'])
    r = {'order': i + 1, 'line': int(el['_line']), 'section': el['_section'], 'pattern': el['pattern']}
    if el.get('method'):
        r['method'] = el['method']
    r.update({'access': el['access'], 'mode': mode, 'roles': roles})
    for extra in sorted(k for k in el if k not in ('pattern', 'method', 'access', '_line', '_section')):
        r.setdefault('extra', {})[extra] = el[extra]
    rules.append(r)


# ---- oddities ---------------------------------------------------------------------------------------------------
def ant_regex(p):
    # Spring AntPathMatcher semantics (approximation): ** = any number of segments, * = within a segment, ? = one char
    if p == '/**':
        return re.compile(r'.*')
    rx, i = '', 0
    while i < len(p):
        if p.startswith('/**', i) and (i + 3 == len(p) or p[i + 3] == '/'):
            rx += '(?:/.*)?'; i += 3
        elif p.startswith('**', i):
            rx += '.*'; i += 2
        elif p[i] == '*':
            rx += '[^/]*'; i += 1
        elif p[i] == '?':
            rx += '[^/]'; i += 1
        else:
            rx += re.escape(p[i]); i += 1
    return re.compile(rx)


def samples(p):
    """Concrete paths a pattern can match, used to test whether an earlier pattern covers it entirely."""
    if '*' not in p and '?' not in p:
        return [p]
    out_ = []
    for star2, star1 in (('', 'x'), ('/x', 'x'), ('/x/y', 'xy')):
        s = re.sub(r'/\*\*', star2, p)
        s = s.replace('**', 'x').replace('*', star1).replace('?', 'z')
        out_.append(s or '/')
    return out_


oddities = []
seen = {}
for r in rules:
    key = (r['pattern'], r.get('method'))
    if key in seen:
        o = seen[key]
        same = (o['access'] == r['access'])
        oddities.append(f"duplicate: order {r['order']} (line {r['line']}) repeats order {o['order']} (line {o['line']}) "
                        f"{r.get('method', '*')} {r['pattern']} " + ('with identical access' if same else
                        f"with DIFFERENT access ({o['access']} vs {r['access']}); the later one is dead"))
    else:
        seen[key] = r
    if r['mode'] == 'unparsed':
        oddities.append(f"unparsed expression: order {r['order']} (line {r['line']}) {r['pattern']}: {r['access']}")
    if r.get('extra'):
        oddities.append(f"unhandled attributes: order {r['order']}: {r['extra']}")
    if not r['pattern'].startswith('/'):
        oddities.append(f"pattern without leading slash: order {r['order']}: {r['pattern']}")
    if r['mode'] == 'any-role' and any(not x.startswith('ROLE_') for x in r['roles']):
        oddities.append(f"role without ROLE_ prefix: order {r['order']}: {r['roles']}")
    if r['mode'] == 'any-role' and len(set(r['roles'])) != len(r['roles']):
        oddities.append(f"repeated role in one rule: order {r['order']}: {r['access']}")

compiled = [(ant_regex(r['pattern']), r) for r in rules]
for r in rules:
    for rx, a in compiled:
        if a['order'] >= r['order']:
            break
        if a.get('method') not in (None, r.get('method')):
            continue
        if (a['pattern'], a.get('method')) == (r['pattern'], r.get('method')):
            break  # reported as duplicate
        if all(rx.fullmatch(s) for s in samples(r['pattern'])):
            diff = '' if a['access'] == r['access'] else f" (access differs: {a['access']} vs {r['access']})"
            oddities.append(f"shadowed: order {r['order']} {r.get('method', '*')} {r['pattern']} is fully covered by earlier "
                            f"order {a['order']} {a.get('method', '*')} {a['pattern']}{diff}")
            break

# the pattern-less catch-all should be last
catch = [r for r in rules if r['pattern'] == '/**' and 'method' not in r]
if catch and catch[0]['order'] != len(rules):
    oddities.append(f"catch-all /** is at order {catch[0]['order']}, not last ({len(rules)}); later rules are unreachable")
for h in other_http:
    oddities.append(f"<sec:http> without intercept-url rules (not part of the matrix): {h}")
roles = sorted({x for r in rules for x in r['roles']})
methods = sorted({r['method'] for r in rules if 'method' in r})


# ---- YAML (hand-written: no PyYAML dependency; JSON scalars are valid YAML) --------------------------------------
def q(v):
    return json.dumps(v, ensure_ascii=False)


lines = [
    '# GENERATED by tools/make-access-matrix.py from opencast/etc/security/mh_default_org.xml. Do not edit by hand.',
    '# Ordered rules; the FIRST matching rule wins (Spring Security intercept-url semantics). Not enforced (ADR-0008).',
    '# `method` absent = all methods. Patterns are Ant style (AntPathRequestMatcher), matched against the servlet path.',
    '# mode: permit-all | any-role (user needs at least one of `roles`) | unparsed (see `access`).',
    '# Not in the matrix: <sec:http pattern="/favicon.ico" security="none"/> (unsecured, listed under `unsecured`).',
    '# Anything matching no rule is denied by the final catch-all; "oddities" lists points for human spot checks.',
    f'source: {q("etc/security/mh_default_org.xml")}',
    f'rule_count: {len(rules)}',
    'unsecured:',
]
for h in other_http:
    if h.get('security') == 'none':
        lines.append(f'  - {{pattern: {q(h["pattern"])}}}')
lines.append(f'roles: [{", ".join(q(x) for x in roles)}]')
lines.append(f'methods: [{", ".join(q(x) for x in methods)}]')
lines.append('oddities:' if oddities else 'oddities: []')
lines += [f'  - {q(o)}' for o in oddities]
lines.append('rules:')
for r in rules:
    parts = [f'order: {r["order"]}', f'line: {r["line"]}', f'section: {q(r["section"])}', f'pattern: {q(r["pattern"])}']
    if 'method' in r:
        parts.append(f'method: {r["method"]}')
    parts += [f'mode: {r["mode"]}', f'roles: [{", ".join(q(x) for x in r["roles"])}]', f'access: {q(r["access"])}']
    lines.append('  - {' + ', '.join(parts) + '}')

os.makedirs(os.path.dirname(os.path.abspath(out)), exist_ok=True)
with open(out, 'w', encoding='utf-8') as f:
    f.write('\n'.join(lines) + '\n')

xml_count = len(re.findall(r'<sec:intercept-url\b', re.sub(r'<!--.*?-->', '', open(src, encoding='utf-8').read(), flags=re.S)))
print(f'intercept-url elements in XML (text count, comments stripped): {xml_count}')
print(f'rules parsed (element count): {len(rules_xml)}')
print(f'rules written to {out}: {len(rules)}')
print(f'oddities: {len(oddities)}')
for o in oddities:
    print('  -', o)
sys.exit(0 if xml_count == len(rules_xml) == len(rules) else 1)
