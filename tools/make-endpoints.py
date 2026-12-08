#!/usr/bin/env python3
"""Generate contract/endpoints.yaml from the JAX-RS / servlet annotations of the Opencast source tree.

Usage: python3 -I tools/make-endpoints.py [classification.csv] [endpoints.yaml]   (reads old-opencast/, see tools/fetch-opencast.sh)

The endpoint list (class, paths, verbs, service registration properties) is extracted from the sources and is
regenerated every run. The classification (external / internal / unknown) is NOT derived: it comes from the
hand-reviewed contract/classification.csv, matched by module + class (+ optional path prefix). Classes without a row
are `unknown`; the script prints them and writes contract/unknowns.md.

classification.csv columns: module,class,path_prefix,method(optional, blank = any),classification,client,node_to_node,reason
(node_to_node = yes when a node-to-node path under /internal/<path> is generated (decision 2026-10-15); was: yes when a *-remote proxy or the dispatcher calls the same path; see ADR-0006 fallback)
extra-endpoints.csv (kind,module,pattern,methods,classification,client,node_to_node,source): servlets, static aliases and
dynamically registered paths that annotations cannot show
  - `class` may be `*` (every class of the module that has no more specific row)
  - `path_prefix` empty = whole class; otherwise the row applies to endpoints whose full path starts with it
  - the most specific row wins (class+prefix > class > module wildcard)

Only the Python 3 standard library is used.
"""
import csv, json, os, re, sys
from collections import OrderedDict

here = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, here)
import oldopencast
root = oldopencast.path()
cls_csv = sys.argv[1] if len(sys.argv) > 1 else os.path.join(here, '..', 'contract', 'classification.csv')
out = sys.argv[2] if len(sys.argv) > 2 else os.path.join(here, '..', 'contract', 'endpoints.yaml')
mods_dir = os.path.join(root, 'modules')

VERBS = ('GET', 'POST', 'PUT', 'DELETE', 'HEAD', 'OPTIONS', 'PATCH')

# ---------------------------------------------------------------- read sources
files = []  # (module, path, text)
for m in sorted(os.listdir(mods_dir)):
    for base, _, fs in os.walk(os.path.join(mods_dir, m, 'src', 'main')):
        for f in fs:
            if f.endswith('.java'):
                p = os.path.join(base, f)
                files.append((m, p, open(p, errors='ignore').read()))

# string constants (simple and Class.NAME) for resolving @Path(CONST + "/x")
consts = {}
CONST_RE = re.compile(r'(?:(?:public|private|protected|static|final)\s+)*String\s+(\w+)\s*=\s*((?:"[^"]*"|\w+(?:\.\w+)?)(?:\s*\+\s*(?:"[^"]*"|\w+(?:\.\w+)?))*)\s*;')
for m, p, t in files:
    cn = os.path.basename(p)[:-5]
    for name, expr in CONST_RE.findall(t):
        consts.setdefault(cn + '.' + name, expr)
        consts.setdefault(name, expr)

def resolve(expr, depth=0):
    """Resolve a Java string expression made of literals and constants; unresolved parts stay as {NAME}."""
    parts = [x.strip() for x in re.split(r'\+(?=(?:[^"]*"[^"]*")*[^"]*$)', expr.strip())]
    res = ''
    for x in parts:
        if x.startswith('"') and x.endswith('"'):
            res += x[1:-1]
        elif x in consts and depth < 5:
            res += resolve(consts[x], depth + 1)
        else:
            res += '<<' + x + '>>'
    return res

def path_arg(s):
    m = re.search(r'@Path\(\s*(?:value\s*=\s*)?(.*?)\s*\)\s*$', s.strip(), re.S)
    return resolve(m.group(1)) if m else None

def join(a, b):
    a = a or ''
    b = b or ''
    j = '/' + a.strip('/') + '/' + b.strip('/')
    j = re.sub(r'/+', '/', j)
    return j if j == '/' else j.rstrip('/')

# ---------------------------------------------------------------- parse JAX-RS classes
CLASS_RE = re.compile(r'^(?:public\s+)?(?:abstract\s+|final\s+)?(class|interface)\s+(\w+)(?:<[^>{]*>)?(?:\s+extends\s+([\w.<>, ?]+?))?(?:\s+implements\s+[^{]+?)?\s*\{', re.M)
SIG_RE = re.compile(r'^  (?:public|protected|private)?\s*(?:static\s+)?(?:final\s+)?(?:synchronized\s+)?[\w<>\[\],.? ]+?\s+(\w+)\s*\(')

def header_annotations(t, pos):
    """Class annotations: text between the previous top-level `;`/`}` (or package/import) and the class decl."""
    start = max(t.rfind(';\n', 0, pos), t.rfind('\n}\n', 0, pos), t.rfind('*/', 0, pos))
    return t[start + 1:pos]

def prop(h, key):
    m = re.search(r'"' + re.escape(key) + r'\s*=\s*([^"]*)"', h)
    return m.group(1) if m else None

STR = r'(?:"[^"]*"|[\w.]+)(?:\s*\+\s*(?:"[^"]*"|[\w.]+))*'
PATH_RE = re.compile(r'^(\s*)@Path\(\s*(?:value\s*=\s*)?(' + STR + r')\s*\)', re.M)
SIG_START = re.compile(r'^  (?:(?:public|protected|private|static|final|synchronized|abstract)\s+)*[\w<>\[\],.? ]+?\s+(\w+)\s*\(')
NOT_SIG = ('return', 'new ', 'throw', 'if', 'for', 'while', 'else', 'try', 'super', 'this')

def methods(t):
    """Methods at indent 2 carrying a verb annotation. Annotation blocks are collected until the signature line."""
    out, pend = [], []
    for ln in t.split('\n'):
        s = ln.rstrip()
        if re.match(r'^  \S', s) and not s.startswith(('  @', '  )', '  //', '  /*', '  *')):
            sig = SIG_START.match(s)
            if sig and not s.lstrip().startswith(NOT_SIG) and not (s.endswith(';') and 'abstract' not in s and not s.rstrip().endswith(');')):
                blob = '\n'.join(pend)
                verbs = [v for v in VERBS if re.search(r'^  @' + v + r'\b', blob, re.M)]
                if verbs:
                    mp = re.search(r'^  @Path\(\s*(?:value\s*=\s*)?(' + STR + r')\s*\)', blob, re.M)
                    prod = re.search(r'^  @Produces\(([^)]*)\)', blob, re.M)
                    cons = re.search(r'^  @Consumes\(([^)]*)\)', blob, re.M)
                    rq = re.search(r'@RestQuery\(\s*name\s*=\s*"([^"]*)"', blob)
                    out.append(OrderedDict(
                        verbs=verbs, path=resolve(mp.group(1)) if mp else '', method=sig.group(1),
                        produces=' '.join(prod.group(1).split()) if prod else None,
                        consumes=' '.join(cons.group(1).split()) if cons else None,
                        rest_query=rq.group(1) if rq else None))
                pend = []
                continue
            if s.startswith('  }') or s.endswith(';') or s.endswith('{'):
                pend = []
                continue
        pend.append(s)
    return out

classes = OrderedDict()
for m, p, t in files:
    for cm in CLASS_RE.finditer(t):
        kind, name, ext = cm.group(1), cm.group(2), cm.group(3)
        if '@Path(' not in t and '@GET' not in t and '@POST' not in t:
            continue
        h = header_annotations(t, cm.start())
        mm = re.search(r'^@Path\(\s*(?:value\s*=\s*)?(' + STR + r')\s*\)', h, re.M)
        cpath = resolve(mm.group(1)) if mm else None
        ms = methods(t[cm.end():])  # first class in file only is reliable; inner classes ignored (indent 2 only)
        if cpath is None and not ms:
            continue
        key = os.path.relpath(p, root)
        if key in classes:
            continue
        rs = re.search(r'@RestService\(\s*name\s*=\s*"([^"]*)"', h)
        classes[key] = OrderedDict(
            module=m, cls=name, kind=kind, file=os.path.relpath(p, root), base_path=cpath,
            extends=(ext or '').split('<')[0].strip() or None,
            service_type=prop(h, 'opencast.service.type'), service_path=prop(h, 'opencast.service.path'),
            job_producer=prop(h, 'opencast.service.jobproducer'),
            rest_service=rs.group(1) if rs else None,
            component=bool(re.search(r'^@Component', h, re.M)), methods=ms)
        break  # one top-level class per file

# inherit methods from base classes in the same module
by_name = {}
for c in classes.values():
    by_name.setdefault(c['cls'], c)
def all_methods(c, seen=()):
    res = list(c['methods'])
    b = by_name.get(c['extends']) if c['extends'] else None
    if b is not None and b['cls'] not in seen:
        res += [dict(x, inherited_from=b['cls']) for x in all_methods(b, seen + (c['cls'],))]
    return res

# ---------------------------------------------------------------- servlets / filters / static
servlets = []
for m, p, t in files:
    ps = re.findall(r'@HttpWhiteboardServletPattern\(\s*(.*?)\s*\)', t)
    for x in ps:
        servlets.append(OrderedDict(module=m, cls=os.path.basename(p)[:-5], pattern=resolve(x), file=os.path.relpath(p, root)))
    for x in re.findall(r'"(?:osgi\.http\.whiteboard\.servlet\.pattern|alias)\s*=\s*([^"]+)"', t):
        servlets.append(OrderedDict(module=m, cls=os.path.basename(p)[:-5], pattern=x.strip(), file=os.path.relpath(p, root)))
static = []
for m in sorted(os.listdir(mods_dir)):
    pp = os.path.join(mods_dir, m, 'pom.xml')
    if os.path.exists(pp):
        for a in re.findall(r'<Http-Alias>([^<]+)</Http-Alias>', open(pp).read()):
            static.append(OrderedDict(module=m, alias=a.strip()))

# ---------------------------------------------------------------- classification
rows = []
if os.path.exists(cls_csv):
    rows = list(csv.DictReader(open(cls_csv)))

row_hits = {}  # row index -> number of endpoints (method x path) that resolve to it

def classify(mod, cls, path, method=None, count=False):
    best, score = None, -1
    for i, r in enumerate(rows):
        if r['module'] != mod:
            continue
        s = 0
        if r['class'] not in ('*', cls):
            continue
        if r['class'] == cls:
            s += 2
        if r.get('method'):
            if r['method'] != method:
                continue
            s += 0.5
        if r['path_prefix']:
            if not path.startswith(r['path_prefix']):
                continue
            s += 1 + len(r['path_prefix']) / 1000.0
        if s > score:
            best, score, bi = r, s, i
    if best is None:
        return OrderedDict(classification='unknown', client='', node_to_node='unknown', reason='no classification row')
    if count:
        row_hits[bi] = row_hits.get(bi, 0) + 1
    return OrderedDict(classification=best['classification'], client=best['client'], node_to_node=best['node_to_node'], reason=best['reason'])

extras = []
extra_csv = os.path.join(os.path.dirname(os.path.abspath(cls_csv)), 'extra-endpoints.csv')
if os.path.exists(extra_csv):
    extras = list(csv.DictReader(open(extra_csv)))

# ---------------------------------------------------------------- emit (JSON-compatible YAML, stdlib only)
def q(x):
    return json.dumps(x, ensure_ascii=False)

lines = ['# GENERATED by tools/make-endpoints.py from the Opencast sources + contract/classification.csv. Do not edit.',
         'schema: 1', 'classes:']
unknown_classes, counts, n_ep, abstract_bases = [], {}, 0, []
for key, c in classes.items():
    ms = all_methods(c)
    base = c['base_path']
    if base is None and c['kind'] == 'class' and not c['component'] and c['extends'] is None and not ms:
        continue
    eps = []
    for x in ms:
        full = join(base if base is not None else (c['service_path'] or ''), x['path']) if base is not None or c['service_path'] else join('', x['path'])
        eps.append((full, x))
    if base is None and not c['service_path']:
        abstract_bases.append(c['module'] + '/' + c['cls'])  # endpoints appear under the subclasses that inherit them
        continue
    cl = classify(c['module'], c['cls'], base or '')
    # a class whose endpoints are classified differently by path prefix is reported as `mixed`
    cls_set = {classify(c['module'], c['cls'], full, v)['classification'] for full, x in eps for v in x['verbs']}
    if len(cls_set) > 1:
        cl = OrderedDict(cl, classification='mixed')
    lines += ['  - module: ' + q(c['module']), '    class: ' + q(c['cls']), '    file: ' + q(c['file']),
              '    base_path: ' + q(base), '    service_type: ' + q(c['service_type']),
              '    service_path: ' + q(c['service_path']), '    job_producer: ' + q(c['job_producer']),
              '    class_classification: ' + q(cl['classification']), '    client: ' + q(cl['client']),
              '    node_to_node: ' + q(cl['node_to_node']),
              '    reason: ' + q(cl['reason']), '    endpoints:']
    if cl['reason'] == 'no classification row':
        unknown_classes.append(c['module'] + '/' + c['cls'])
    for full, x in sorted(eps, key=lambda e: (e[0], e[1]['verbs'])):
        for v in x['verbs']:
            ec = classify(c['module'], c['cls'], full, v, count=True)
            counts[ec['classification']] = counts.get(ec['classification'], 0) + 1
            n_ep += 1
            lines.append('      - {method: %s, path: %s, java: %s, classification: %s%s%s%s%s}' % (
                v, q(full), q(x['method'] + ('' if 'inherited_from' not in x else ' (from ' + x['inherited_from'] + ')')),
                q(ec['classification']),
                (', client: ' + q(ec['client'])) if ec['client'] != cl['client'] else '',
                (', node_to_node: ' + q(ec['node_to_node'])) if ec['node_to_node'] != cl['node_to_node'] else '',
                (', consumes: ' + q(x['consumes'])) if x['consumes'] else '',
                (', internal_path: ' + q('/internal' + full)) if ec['node_to_node'] == 'yes' else ''))
lines += ['# abstract bases (no @Path of their own; endpoints are listed under the subclasses): ' + ', '.join(abstract_bases)]
xmap = {x['pattern']: x for x in extras}
lines += ['servlets:  # discovered from @HttpWhiteboardServletPattern; classification from extra-endpoints.csv']
for s_ in servlets:
    x = xmap.pop(s_['pattern'], None)
    lines.append('  - {module: %s, class: %s, pattern: %s, classification: %s, client: %s, node_to_node: %s}' % (
        q(s_['module']), q(s_['cls']), q(s_['pattern']), q(x['classification'] if x else 'unknown'),
        q(x['client'] if x else ''), q(x['node_to_node'] if x else 'unknown')))
lines += ['static_aliases:  # discovered from <Http-Alias> in module poms']
for s_ in static:
    x = xmap.pop(s_['alias'], None)
    lines.append('  - {module: %s, alias: %s, classification: %s, client: %s, node_to_node: %s}' % (
        q(s_['module']), q(s_['alias']), q(x['classification'] if x else 'unknown'),
        q(x['client'] if x else ''), q(x['node_to_node'] if x else 'unknown')))
lines += ['manual:  # not discoverable from annotations; hand-maintained in extra-endpoints.csv']
for x in extras:
    if x['pattern'] in xmap:
        lines.append('  - {kind: %s, module: %s, pattern: %s, methods: %s, classification: %s, client: %s, node_to_node: %s, source: %s}' % (
            q(x['kind']), q(x['module']), q(x['pattern']), q(x['methods']), q(x['classification']), q(x['client']),
            q(x['node_to_node']), q(x['source'])))

os.makedirs(os.path.dirname(os.path.abspath(out)), exist_ok=True)
open(out, 'w').write('\n'.join(lines) + '\n')
print('%d classes, %d endpoints (method x path), %d servlets, %d static aliases -> %s' % (
    len([c for c in classes.values()]), n_ep, len(servlets), len(static), out))
print('endpoint classification counts:', counts)
unk = os.path.join(os.path.dirname(os.path.abspath(out)), 'unknowns.md')
ul = ['# Unknowns for human review', '',
      'GENERATED by tools/make-endpoints.py from contract/classification.csv (rows with classification `unknown`).',
      'Resolve by editing classification.csv (set classification, client, node_to_node, reason) and re-running the script.',
      'Additional hand-written questions: contract/unknowns-manual.md.', '']
seen = set()
ul[4:4] = ['Each bullet below is one classification row, and a row usually covers a whole class or path prefix (class `*`',
           'means every endpoint of the module that has no more specific row). The number in brackets is how many',
           'endpoints (method x path) the row covers, so a few bullets can stand for many endpoints.', '']
for i_, r_ in enumerate(rows):
    if r_['classification'] == 'unknown':
        ul.append('- **%s / %s** %s%s [%d endpoints]: %s' % (r_['module'], r_['class'], ('prefix `%s` ' % r_['path_prefix']) if r_['path_prefix'] else '',
                  ('method %s ' % r_['method']) if r_.get('method') else '', row_hits.get(i_, 0), r_['reason']))
for k in unknown_classes:
    ul.append('- **%s**: no classification row at all' % k)
open(unk, 'w').write('\n'.join(ul) + '\n')
if unknown_classes:
    print('classes without classification row (%d):' % len(unknown_classes))
    for k in unknown_classes:
        print('  ', k)
