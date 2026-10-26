#!/usr/bin/env python3
"""Port-diff report: what a human has to look at in a ported Opencast module.

Usage (from ai-rewrite/):
    python3 -I tools/port-report.py [--modules a,b] [--out tools/out] [--max-hunk-lines 80]
                                    [--opencast ../opencast] [--skeleton skeleton/modules]
                                    [--rules tools/port-rules.json] [--map tools/port-map.csv]

For every Java file of a new subproject it finds the original in opencast/modules (tools/port-map.csv, else the same
package path), predicts the port by applying the mechanical rules of tools/port-rules.json to the OLD file, and diffs
that prediction against the NEW file. Whatever differs is "residue" and the only part that needs human attention.
Comments, imports and code are compared separately; whitespace, wrapping, import order and the licence header are
ignored. Output: <out>/port-report.md (summary), <out>/modules/<module>.md (details) and <out>/port-report.json.
Python 3 standard library only. Reads opencast/ and skeleton/ only, writes only below --out.
"""
import argparse, collections, csv, datetime, difflib, json, os, re, sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
SRC_KINDS = (('main', 'src/main/java/'), ('test', 'src/test/java/'))
KEYWORDS = {'if', 'for', 'while', 'switch', 'catch', 'synchronized', 'return', 'throw', 'new', 'else', 'try', 'do',
            'super', 'this', 'assert', 'case', 'yield'}


# ---------------------------------------------------------------- lexing

def lex(text):
    """Return (code, comments): code has comment characters blanked (newlines and string literals kept),
    comments is a list of (line, text)."""
    out, comments = [], []
    i, n, line = 0, len(text), 1
    while i < n:
        c = text[i]
        two = text[i:i + 2]
        if two == '//':
            j = text.find('\n', i)
            j = n if j < 0 else j
            comments.append((line, text[i + 2:j]))
            out.append(' ' * (j - i))
            i = j
        elif two == '/*':
            j = text.find('*/', i + 2)
            j = n if j < 0 else j + 2
            chunk = text[i:j]
            comments.append((line, chunk))
            out.append(re.sub(r'[^\n]', ' ', chunk))
            line += chunk.count('\n')
            i = j
        elif text.startswith('"""', i):
            j = text.find('"""', i + 3)
            j = n if j < 0 else j + 3
            out.append(text[i:j])
            line += text[i:j].count('\n')
            i = j
        elif c in '"\'':
            j = i + 1
            while j < n and text[j] != c and text[j] != '\n':
                j += 2 if text[j] == '\\' else 1
            j = min(j + 1, n)
            out.append(text[i:j])
            i = j
        else:
            if c == '\n':
                line += 1
            out.append(c)
            i += 1
    return ''.join(out), comments


IMPORT_RE = re.compile(r'^\s*import\s+(static\s+)?([\w.*]+)\s*;', re.M)


class Parsed:
    """A Java file split into code lines, imports and comments."""

    def __init__(self, text, header_marker):
        self.text = text
        code, comments = lex(text)
        self.header = False
        if comments and header_marker in comments[0][1] and comments[0][0] == 1:
            self.header = True
            comments = comments[1:]
        self.comments = comments
        self.code = code
        self.imports = set()

    def split_imports(self):
        for m in IMPORT_RE.finditer(self.code):
            self.imports.add(('static ' if m.group(1) else '') + m.group(2))
        self.code = IMPORT_RE.sub(lambda m: '', self.code)

    def lines(self):
        res = []
        for no, raw in enumerate(self.code.split('\n'), 1):
            t = ' '.join(raw.split())
            if t:
                res.append((no, t))
        return res


# ---------------------------------------------------------------- rules / prediction

class Rules:
    def __init__(self, path):
        with open(path) as f:
            d = json.load(f)
        self.d = d
        self.marker = d['license_header_marker']
        self.prefix = [(r['id'], re.compile(r['from']), r['to']) for r in d.get('rename_prefix', [])]
        self.annotations = d.get('annotations', [])
        self.drop_prefixes = tuple(d.get('import_drop_prefixes', []))
        self.line_rules = [(r['id'], re.compile(r['pattern']), r['replace']) for r in d.get('line_rules', [])]
        self.osgi = re.compile(d['osgi_patterns'])
        self.disabled = tuple(d.get('disabled_test_markers', []))


def apply_annotations(code, imports, rules, fired, added):
    """Replace OSGi DS annotations (with balanced arguments) according to the rules."""
    for r in rules.annotations:
        if not any(i.startswith(r['requires_import']) for i in imports):
            continue
        pat = re.compile(r'@' + r['name'] + r'\b(?!\s*\.)')
        res, pos = [], 0
        for m in pat.finditer(code):
            if m.start() < pos:
                continue
            end = m.end()
            k = end
            while k < len(code) and code[k] in ' \t\r\n':
                k += 1
            if k < len(code) and code[k] == '(':
                depth, k2 = 0, k
                while k2 < len(code):
                    ch = code[k2]
                    if ch == '"':
                        k2 += 1
                        while k2 < len(code) and code[k2] != '"':
                            k2 += 2 if code[k2] == '\\' else 1
                    elif ch == '(':
                        depth += 1
                    elif ch == ')':
                        depth -= 1
                        if depth == 0:
                            break
                    k2 += 1
                end = k2 + 1
            span = code[m.start():end]
            res.append(code[pos:m.start()])
            res.append(r['replace'] + '\n' * span.count('\n'))
            pos = end
            fired[r['id']] += 1
            added.add(r['add_import'])
        res.append(code[pos:])
        code = ''.join(res)
    return code


def predict(old_text, rules, subst):
    """Apply the mechanical rules to the old file; return (Parsed, fired Counter)."""
    fired = collections.Counter()
    text = old_text
    for a, b in subst:
        if a in text:
            fired['map-subst ' + a + '=>' + b] += text.count(a)
            text = text.replace(a, b)
    for rid, rx, to in rules.prefix:
        text, n = rx.subn(to, text)
        if n:
            fired[rid] += n
    p = Parsed(text, rules.marker)
    imports_before = set(m.group(2) for m in IMPORT_RE.finditer(p.code))
    added = set()
    p.code = apply_annotations(p.code, imports_before, rules, fired, added)
    p.split_imports()
    keep = set()
    for i in p.imports:
        if i.startswith(rules.drop_prefixes):
            fired['drop-import-osgi-ds'] += 1
        else:
            keep.add(i)
    p.imports = keep | added
    return p, fired


def apply_line_rules(lines, rules, fired):
    out = []
    for no, t in lines:
        for rid, rx, to in rules.line_rules:
            t2 = rx.sub(to, t)
            if t2 != t:
                fired[rid] += 1
                t = ' '.join(t2.split())
        if t:
            out.append((no, t))
    return out


# ---------------------------------------------------------------- diffing

def diff_lines(a, b):
    """a, b: lists of (lineno, text). Returns dict with matched_new, removed_old, hunks (non-format-only)."""
    sm = difflib.SequenceMatcher(None, [t for _, t in a], [t for _, t in b], autojunk=False)
    matched = 0
    removed = 0
    fmt = 0
    hunks = []
    for tag, i1, i2, j1, j2 in sm.get_opcodes():
        if tag == 'equal':
            matched += j2 - j1
            continue
        old, new = a[i1:i2], b[j1:j2]
        if ''.join(t for _, t in old).replace(' ', '') == ''.join(t for _, t in new).replace(' ', ''):
            matched += len(new)
            fmt += len(new)
            continue
        removed += len(old)
        hunks.append({'old': old, 'new': new})
    return {'matched_new': matched, 'removed_old': removed, 'fmt': fmt, 'hunks': hunks, 'total_new': len(b)}


WORD_RE = re.compile(r'\S+')


def comment_words(comments):
    words = []
    for _, c in comments:
        c = re.sub(r'^\s*/?\*+/?|\*/\s*$', ' ', c, flags=re.M)
        c = re.sub(r'(?m)^\s*\*', ' ', c)
        words += WORD_RE.findall(c.replace('/*', ' ').replace('*/', ' '))
    return [w for w in words if w not in ('*', '**', '/', '//')]


def diff_words(a, b):
    """Return (added, removed, samples) of word streams."""
    if len(a) + len(b) > 40000:
        ca, cb = collections.Counter(a), collections.Counter(b)
        return sum((cb - ca).values()), sum((ca - cb).values()), []
    sm = difflib.SequenceMatcher(None, a, b, autojunk=False)
    add = rem = 0
    samples = []
    for tag, i1, i2, j1, j2 in sm.get_opcodes():
        if tag == 'equal':
            continue
        add += j2 - j1
        rem += i2 - i1
        samples.append((' '.join(a[i1:i2]), ' '.join(b[j1:j2])))
    return add, rem, samples


METHOD_RE = re.compile(
    r'^[ \t]*(?:(?:public|protected|private|static|abstract|final|default|synchronized|native)[ \t]+)*'
    r'(?:<[^>\n]+>[ \t]+)?[\w<>\[\],.?&]+(?:[ \t]+[\w<>\[\],.?&]+)*?[ \t]+(\w+)[ \t]*\(', re.M)


def method_names(code):
    """Names of declared methods, best effort (a line that looks like '<type> name(')."""
    names = set()
    for line in code.split('\n'):
        m = METHOD_RE.match(line)
        if not m:
            continue
        head = line.split()
        if m.group(1) in KEYWORDS or head[0] in KEYWORDS or '=' in line[:m.end()]:
            continue
        names.add(m.group(1))
    return names


TEST_RE = re.compile(r'@Test\b(?:\s*\([^)]*\))?\s*(?:@\w+(?:\([^)]*\))?\s*)*(?:public\s+)?(?:void\s+)?(\w+)\s*\(')


def test_names(code):
    return set(TEST_RE.findall(code))


# ---------------------------------------------------------------- pairing

class OldIndex:
    def __init__(self, modules_dir):
        self.by_path = collections.defaultdict(list)  # (kind, relpath) -> [(module, abspath)]
        self.by_module = collections.defaultdict(list)  # module -> [(kind, relpath, abspath)]
        for mod in sorted(os.listdir(modules_dir)):
            base = os.path.join(modules_dir, mod)
            for kind, sub in SRC_KINDS:
                top = os.path.join(base, sub)
                for dp, _, fs in os.walk(top):
                    for f in fs:
                        if f.endswith('.java'):
                            ap = os.path.join(dp, f)
                            rel = os.path.relpath(ap, top)
                            self.by_path[(kind, rel)].append((mod, ap))
                            self.by_module[mod].append((kind, rel, ap))


def read_map(path):
    modules, files, new = {}, collections.defaultdict(dict), {}
    if not os.path.exists(path):
        return modules, files, new
    with open(path, newline='') as f:
        for row in csv.reader(f):
            if not row or row[0].startswith('#') or len(row) < 2:
                continue
            row += [''] * (7 - len(row))
            kind, nm, olds, nfile, ofile, subst = row[:6]
            note = ','.join(row[6:]).strip()
            sub = [tuple(s.split('=>', 1)) for s in subst.split(';') if '=>' in s]
            if kind == 'module':
                modules[nm] = {'old': olds.split(), 'subst': sub, 'note': note}
            elif kind == 'file':
                om, op = ofile.split(':', 1)
                files[nm][nfile] = {'old_module': om, 'old_path': op, 'subst': sub, 'note': note}
            elif kind == 'new':
                new[nm] = note
    return modules, files, new


def read_text(p):
    with open(p, encoding='utf-8', errors='replace') as f:
        return f.read()


# ---------------------------------------------------------------- analysis of one pair

def analyse_pair(newp, oldp, rules, subst, fired_total):
    new_text, old_text = read_text(newp), read_text(oldp)
    res = {'identical': new_text == old_text}
    nw = Parsed(new_text, rules.marker)
    nw.split_imports()
    raw = Parsed(old_text, rules.marker)
    raw.split_imports()
    pred, fired = predict(old_text, rules, subst)
    if raw.header and not nw.header:
        fired['license-header-dropped'] += 1
    nlines = nw.lines()
    rlines = raw.lines()
    plines = apply_line_rules(pred.lines(), rules, fired)
    d_raw = diff_lines(rlines, nlines)
    d_pred = diff_lines(plines, nlines)
    res['code_lines'] = len(nlines)
    res['unchanged_lines'] = d_raw['matched_new']
    res['mechanical_lines'] = max(0, d_pred['matched_new'] - d_raw['matched_new'])
    res['residue_lines'] = len(nlines) - d_pred['matched_new']
    res['removed_lines'] = d_pred['removed_old']
    res['hunks'] = d_pred['hunks']
    res['old_code_lines'] = len(rlines)
    # imports: removed imports are fine when the simple name is no longer used (checkstyle unused-import rule)
    used_text = new_text
    def unused(i):
        sn = i.split('.')[-1]
        return sn != '*' and not re.search(r'\b' + re.escape(sn) + r'\b', nw.code + ' '.join(c for _, c in nw.comments))
    miss = [i for i in sorted(pred.imports - nw.imports) if not unused(i)]
    extra = sorted(nw.imports - pred.imports)
    imp_unch = len(raw.imports & nw.imports)
    imp_mech = len((pred.imports & nw.imports) - raw.imports)
    res['import_missing'] = miss      # predicted but absent in new and still needed: dropped/replaced
    res['import_extra'] = extra       # present in new, not predicted
    res['import_unused_removed'] = len(pred.imports - nw.imports) - len(miss)
    # comments
    wa, wr, samples = diff_words(comment_words(pred.comments), comment_words(nw.comments))
    res['comment_added'], res['comment_removed'], res['comment_samples'] = wa, wr, samples
    # methods / tests
    res['methods_dropped'] = sorted(method_names(pred.code) - method_names(nw.code))
    res['methods_added'] = sorted(method_names(nw.code) - method_names(pred.code))
    res['tests_dropped'] = sorted(test_names(pred.code) - test_names(nw.code))
    res['tests_added'] = sorted(test_names(nw.code) - test_names(pred.code))
    res['newly_disabled'] = sum(new_text.count(m) - old_text.count(m) for m in rules.disabled)
    # OSGi uses in the old file
    osgi = []
    osgi = []
    osgi_names = set(i.split('.')[-1] for i in raw.imports
                     if i.startswith('org.osgi.') and not i.startswith('org.osgi.service.component.annotations.'))
    name_rx = re.compile(r'\b(' + '|'.join(sorted(osgi_names)) + r')\b') if osgi_names else None
    fqn_rx = re.compile(r'org\.osgi\.[\w.]+')
    for no, t in rlines:
        if (name_rx and name_rx.search(t)) or fqn_rx.search(t):
            osgi.append((no, t))
    res['osgi'] = osgi
    new_set = set(t for _, t in nlines)
    osgi_out = []
    for no, t in osgi:
        hunk = next((h for h in d_pred['hunks'] if any(o[1] == t for o in h['old'])), None)
        if t in new_set:
            osgi_out.append({'line': no, 'old': t, 'status': 'KEPT', 'new': []})
        elif hunk is not None and hunk['new']:
            osgi_out.append({'line': no, 'old': t, 'status': 'replaced', 'new': [x[1] for x in hunk['new'][:4]]})
        else:
            osgi_out.append({'line': no, 'old': t, 'status': 'removed', 'new': []})
    res['osgi'] = osgi_out
    res['mech_imports'] = len(raw.imports ^ pred.imports) // 2 + len(raw.imports - pred.imports) % 1 if False else len(pred.imports - raw.imports)
    fired_total.update(fired)
    res['fired'] = dict(fired)
    # classification
    # import lines count like code lines: unchanged / mechanical / residue (added unexplained) / removed (still needed)
    res['code_lines'] += len(nw.imports)
    res['unchanged_lines'] += imp_unch
    res['mechanical_lines'] += imp_mech
    res['residue_lines'] += len(extra)
    res['removed_lines'] += len(miss)
    code_res = res['residue_lines'] + res['removed_lines']
    imp_res = len(miss) + len(extra)
    code_res_only = code_res - imp_res
    if res['identical']:
        res['class'] = 'unchanged'
    elif code_res == 0 and wa + wr == 0:
        res['class'] = 'mechanical'
    elif code_res == 0:
        res['class'] = 'comments-only'
    else:
        res['class'] = 'residue'
    res['code_residue'] = code_res
    res['import_residue'] = imp_res
    return res


def loc_of(path):
    return len(Parsed(read_text(path), '\0').lines()) if path else 0


# ---------------------------------------------------------------- main

def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('--modules', help='comma separated new subprojects (default: all with Java sources)')
    ap.add_argument('--out', default=os.path.join(HERE, 'out'))
    ap.add_argument('--opencast', default=os.path.join(os.path.dirname(ROOT), 'opencast'))
    ap.add_argument('--skeleton', default=os.path.join(ROOT, 'skeleton', 'modules'))
    ap.add_argument('--rules', default=os.path.join(HERE, 'port-rules.json'))
    ap.add_argument('--map', default=os.path.join(HERE, 'port-map.csv'))
    ap.add_argument('--ledger', default=os.path.join(ROOT, 'ledger', 'modules.csv'))
    ap.add_argument('--max-hunk-lines', type=int, default=80, help='residue lines shown per file in module details')
    a = ap.parse_args()

    rules = Rules(a.rules)
    idx = OldIndex(os.path.join(a.opencast, 'modules'))
    mmap, fmap, newmods = read_map(a.map)
    ledger = {}
    if os.path.exists(a.ledger):
        with open(a.ledger, newline='') as f:
            ledger = {r['module']: r for r in csv.DictReader(f)}

    mods = [m.strip() for m in a.modules.split(',')] if a.modules else sorted(
        m for m in os.listdir(a.skeleton) if os.path.isdir(os.path.join(a.skeleton, m, 'src')))
    fired_total = collections.Counter()
    fired_by_mod = collections.defaultdict(collections.Counter)
    results = {}
    claimed = set()  # old (module, kind, rel) paired by any new file
    for m in mods:
        info = mmap.get(m, {})
        preferred = info.get('old') or ([m] if m in idx.by_module else [])
        msub = info.get('subst', [])
        files = []
        for kind, sub in SRC_KINDS:
            top = os.path.join(a.skeleton, m, sub)
            for dp, _, fs in os.walk(top):
                for f in sorted(fs):
                    if not f.endswith('.java'):
                        continue
                    np_ = os.path.join(dp, f)
                    rel = os.path.relpath(np_, top)
                    ov = fmap.get(m, {}).get(rel)
                    pair = via = None
                    subst = list(msub)
                    if ov:
                        for k2 in (kind,) + tuple(k for k, _ in SRC_KINDS if k != kind):
                            for mod, p in idx.by_path.get((k2, ov['old_path']), []):
                                if mod == ov['old_module']:
                                    pair, via, okind, orel = (mod, p), 'map', k2, ov['old_path']
                        subst += ov['subst']
                    if not pair:
                        cands = idx.by_path.get((kind, rel), [])
                        for mod in preferred:
                            hit = [c for c in cands if c[0] == mod]
                            if hit:
                                pair, via, okind, orel = hit[0], 'module', kind, rel
                                break
                        if not pair and cands and m not in newmods:
                            pair, via, okind, orel = cands[0], 'fqn' + ('' if len(cands) == 1 else '(ambiguous)'), kind, rel
                    if pair:
                        claimed.add((pair[0], okind, orel))
                        fr = collections.Counter()
                        r = analyse_pair(np_, pair[1], rules, subst, fr)
                        fired_by_mod[m].update(fr)
                        r.update({'old_module': pair[0], 'old_rel': orel, 'via': via})
                    else:
                        r = {'class': 'added', 'code_lines': loc_of(np_), 'tests_added': sorted(test_names(read_text(np_))),
                             'methods_added': sorted(method_names(read_text(np_)))}
                    r.update({'kind': kind, 'rel': rel, 'path': os.path.relpath(np_, a.skeleton)})
                    files.append(r)
        # unported old files in the old modules this subproject draws from
        unported = []
        for om in sorted(set(preferred)):
            for kind, rel, p in idx.by_module.get(om, []):
                if (om, kind, rel) not in claimed:
                    unported.append({'old_module': om, 'kind': kind, 'rel': rel, 'loc': loc_of(p), 'path': p})
        results[m] = {'files': files, 'unported': unported, 'preferred': preferred}
    # the unported list must see claims of all modules (e.g. DBSession moved to persistence)
    for m, r in results.items():
        r['unported'] = [u for u in r['unported'] if (u['old_module'], u['kind'], u['rel']) not in claimed]

    write_reports(a, results, mmap, newmods, ledger, fired_by_mod, rules)


# ---------------------------------------------------------------- reporting

GEN = ('<!-- GENERATED by tools/port-report.py on {ts}. Do not edit; re-run the tool. '
       'Rules: tools/port-rules.json, pairing: tools/port-map.csv. -->\n')


def agg(files):
    c = collections.Counter()
    for f in files:
        c['files'] += 1
        c['cls_' + f['class']] += 1
        if f['class'] == 'added':
            c['added_loc'] += f['code_lines']
            continue
        for k in ('code_lines', 'unchanged_lines', 'mechanical_lines', 'residue_lines', 'removed_lines',
                  'code_residue', 'import_residue', 'mech_imports', 'comment_added', 'comment_removed'):
            c[k] += f[k]
        c['dropped_methods'] += len(f['methods_dropped'])
        c['osgi_uses'] += len(f['osgi'])
    return c


def links_for(a, m, olds, ledger):
    out = []
    names = {m} | set(olds)
    for n in sorted(names):
        r = ledger.get(n)
        if r and r.get('notes'):
            out.append('ledger `%s` (%s/%s): %s' % (n, r.get('action', ''), r.get('status', ''), r['notes']))
    cands = []
    for d in ('tasks/proposals', 'decisions'):
        dd = os.path.join(ROOT, d)
        if os.path.isdir(dd):
            cands += [os.path.join(dd, f) for f in sorted(os.listdir(dd)) if f.endswith('.md')]
    for sub in (m,):
        rd = os.path.join(a.skeleton, sub, 'README.md')
        if os.path.exists(rd):
            cands.append(rd)
    for p in cands:
        t = read_text(p)
        if any(re.search(r'(?<![\w-])' + re.escape(n) + r'(?![\w-])', t) for n in names):
            out.append('see [%s](%s)' % (os.path.relpath(p, ROOT), os.path.relpath(p, os.path.join(a.out, 'modules'))))
    return out


def pct(x, total):
    return '%d%%' % round(100.0 * x / total) if total else '-'


def write_reports(a, results, mmap, newmods, ledger, fired_by_mod, rules):
    ts = datetime.datetime.now().strftime('%Y-%m-%d %H:%M')
    os.makedirs(os.path.join(a.out, 'modules'), exist_ok=True)
    rows = []
    summary_json = {}
    for m, r in results.items():
        c = agg(r['files'])
        rows.append((m, c, r))
        summary_json[m] = {'counts': dict(c), 'files': [{k: v for k, v in f.items() if k not in ('hunks',)} for f in r['files']],
                           'unported': [{k: v for k, v in u.items() if k != 'path'} for u in r['unported']]}
    rows.sort(key=lambda x: -(x[1]['code_residue'] + x[1]['added_loc']))
    L = [GEN.format(ts=ts), '# Port-diff report (generated)\n',
         'Pairs every Java file of a new subproject with its Opencast original, applies the mechanical conversion rules '
         '([port-rules.json](../port-rules.json)) to the old file and diffs the result against the new one. '
         '**Residue** is what is left and what a human needs to read; everything else is predicted-mechanical. '
         'Whitespace, wrapping, import order and licence headers are ignored; comments, imports and code are judged separately. '
         'Only `.java` files are compared (resources, poms and config are not).\n',
         '## Summary (sorted by code residue + added LOC)\n',
         '| module | files | unchanged | mechanical | comments only | **residue** | added | lines (code+imports): unchanged / mechanical / **residue** / old removed | import residue | added LOC | unported old files | dropped methods | OSGi uses |',
         '|---|--:|--:|--:|--:|--:|--:|---|--:|--:|--:|--:|--:|']
    L[-1] = '|---|--:|--:|--:|--:|--:|--:|---|--:|--:|--:|--:|--:|'
    tot = collections.Counter()
    for m, c, r in rows:
        tot.update(c)
        tot['unported'] += len(r['unported'])
        L.append('| [%s](modules/%s.md) | %d | %d | %d | %d | **%d** | %d | %d / %d / **%d** / %d | %d | %d | %d | %d | %d |' % (
            m, m, c['files'], c['cls_unchanged'], c['cls_mechanical'], c['cls_comments-only'], c['cls_residue'],
            c['cls_added'], c['unchanged_lines'], c['mechanical_lines'], c['residue_lines'], c['removed_lines'],
            c['import_residue'], c['added_loc'], len(r['unported']), c['dropped_methods'], c['osgi_uses']))
    L.append('| **total** | %d | %d | %d | %d | **%d** | %d | %d / %d / **%d** / %d | %d | %d | %d | %d | %d |' % (
        tot['files'], tot['cls_unchanged'], tot['cls_mechanical'], tot['cls_comments-only'], tot['cls_residue'],
        tot['cls_added'], tot['unchanged_lines'], tot['mechanical_lines'], tot['residue_lines'], tot['removed_lines'],
        tot['import_residue'], tot['added_loc'], tot['unported'], tot['dropped_methods'], tot['osgi_uses']))
    L.append('')
    paired_lines = tot['unchanged_lines'] + tot['mechanical_lines'] + tot['residue_lines']
    L.append('Of %d code lines in files that have an original: %s unchanged, %s mechanical, %s residue. '
             'Plus %d lines in files without an original (added).\n' % (
                 paired_lines, pct(tot['unchanged_lines'], paired_lines), pct(tot['mechanical_lines'], paired_lines),
                 pct(tot['residue_lines'], paired_lines), tot['added_loc']))
    L.append('## Mechanical rules fired (all modules)\n')
    allf = collections.Counter()
    for m in fired_by_mod:
        allf.update(fired_by_mod[m])
    L.append('| rule | applications |\n|---|--:|')
    for k, v in allf.most_common():
        L.append('| `%s` | %d |' % (k, v))
    L.append('')
    L.append('Details per module: `modules/<module>.md`. Machine-readable: `port-report.json`.\n')
    with open(os.path.join(a.out, 'port-report.md'), 'w') as f:
        f.write('\n'.join(L))
    with open(os.path.join(a.out, 'port-report.json'), 'w') as f:
        json.dump({'generated': ts, 'modules': summary_json}, f, indent=1, default=list)
    for m, c, r in rows:
        with open(os.path.join(a.out, 'modules', m + '.md'), 'w') as f:
            f.write(module_md(a, m, c, r, mmap, newmods, ledger, fired_by_mod[m], ts))
    print('wrote', os.path.join(a.out, 'port-report.md'), 'and', len(rows), 'module files')
    print(open(os.path.join(a.out, 'port-report.md')).read().split('## Mechanical')[0])


def module_md(a, m, c, r, mmap, newmods, ledger, fired, ts):
    files = r['files']
    L = [GEN.format(ts=ts), '# Port details: `%s`\n' % m]
    if m in newmods:
        L.append('New module without an original: %s\n' % newmods[m])
    elif r['preferred']:
        L.append('Originals drawn from: %s\n' % ', '.join('`%s`' % x for x in r['preferred']))
    if m in mmap and mmap[m].get('note'):
        L.append(mmap[m]['note'] + '\n')
    L.append('| | files | code lines |\n|---|--:|--:|')
    L.append('| unchanged | %d | %d |' % (c['cls_unchanged'], c['unchanged_lines']))
    L.append('| mechanical only | %d | %d |' % (c['cls_mechanical'], c['mechanical_lines']))
    L.append('| comments differ only | %d | |' % c['cls_comments-only'])
    L.append('| **with residue** | %d | %d (+%d old lines removed) |' % (c['cls_residue'], c['residue_lines'], c['removed_lines']))
    L.append('| added (no original) | %d | %d |' % (c['cls_added'], c['added_loc']))
    L.append('| unported old files | %d | %d |\n' % (len(r['unported']), sum(u['loc'] for u in r['unported'])))
    lk = links_for(a, m, r['preferred'], ledger)
    if lk:
        L.append('## Ledger notes and deviations\n')
        L += ['- ' + x for x in lk]
        L.append('')
    if fired:
        L.append('## Mechanical rules applied\n')
        L.append(', '.join('`%s` ×%d' % kv for kv in fired.most_common()) + '\n')
    # OSGi
    osgi = [(f, o) for f in files if f['class'] != 'added' for o in f['osgi']]
    if osgi:
        L.append('## OSGi API uses in the originals and what replaced them\n')
        L.append('| file | old line | status | new code (first lines) |\n|---|---|---|---|')
        for f, o in osgi:
            L.append('| `%s` | `%s` | %s | %s |' % (f['rel'].split('/')[-1], o['old'][:90].replace('|', '\\|'), o['status'],
                                                  '<br>'.join('`%s`' % x[:90].replace('|', '\\|') for x in o['new']) or ''))
        L.append('')
    # residue
    res = sorted([f for f in files if f['class'] == 'residue'], key=lambda f: -(f['code_residue'] + f['import_residue']))
    L.append('## Files with residue (%d)\n' % len(res))
    for f in res:
        L.append('### `%s`%s\n' % (f['rel'], ' (%s)' % f['kind'] if f['kind'] == 'test' else ''))
        L.append('old: `%s/%s` (%s) · code residue +%d/-%d lines · import residue %d · comment words +%d/-%d\n' % (
            f['old_module'], f['old_rel'], f['via'], f['residue_lines'], f['removed_lines'], f['import_residue'],
            f['comment_added'], f['comment_removed']))
        if f['import_missing'] or f['import_extra']:
            L.append('imports: ' + ', '.join(['-`%s`' % i for i in f['import_missing']] + ['+`%s`' % i for i in f['import_extra']]) + '\n')
        if f['methods_dropped']:
            L.append('dropped methods: ' + ', '.join('`%s`' % x for x in f['methods_dropped']) + '\n')
        if f['tests_dropped']:
            L.append('**dropped tests:** ' + ', '.join('`%s`' % x for x in f['tests_dropped']) + '\n')
        if f['newly_disabled'] > 0:
            L.append('**newly disabled tests: %d**\n' % f['newly_disabled'])
        if f['hunks']:
            L.append('```diff')
            shown = 0
            for h in f['hunks']:
                if shown >= a.max_hunk_lines:
                    L.append('... (%d more residue hunks, see the file)' % (len(f['hunks']) - f['hunks'].index(h)))
                    break
                first = h['new'][0][0] if h['new'] else (h['old'][0][0] if h['old'] else 0)
                L.append('@@ new line %d @@' % first)
                for _, t in h['old']:
                    L.append('- ' + t[:200])
                for _, t in h['new']:
                    L.append('+ ' + t[:200])
                shown += len(h['old']) + len(h['new'])
            L.append('```\n')
    com = [f for f in files if f['class'] == 'comments-only']
    if com:
        L.append('## Comment-only differences (%d files)\n' % len(com))
        for f in com:
            ex = f['comment_samples'][:2]
            L.append('- `%s`: +%d/-%d words%s' % (f['rel'], f['comment_added'], f['comment_removed'],
                                                  ' — e.g. "%s" → "%s"' % (ex[0][0][:70], ex[0][1][:70]) if ex else ''))
        L.append('')
    mech = [f for f in files if f['class'] == 'mechanical']
    if mech:
        L.append('## Mechanical-only files (%d)\n' % len(mech))
        L.append('<details><summary>list</summary>\n')
        L += ['- `%s` (rules: %s)' % (f['rel'], ', '.join(sorted(f['fired'])) or 'formatting/imports only') for f in mech]
        L.append('\n</details>\n')
    add = [f for f in files if f['class'] == 'added']
    if add:
        L.append('## Added files (no original) (%d)\n' % len(add))
        L.append('| file | code lines | tests |\n|---|--:|---|')
        for f in sorted(add, key=lambda f: -f['code_lines']):
            L.append('| `%s` | %d | %s |' % (f['rel'], f['code_lines'], ', '.join(f['tests_added'][:6]) + (' …' if len(f['tests_added']) > 6 else '')))
        L.append('')
    if r['unported']:
        L.append('## Old files not ported to any new subproject (%d)\n' % len(r['unported']))
        L.append('<details><summary>list</summary>\n')
        L += ['- `%s:%s` (%s, %d lines)' % (u['old_module'], u['rel'], u['kind'], u['loc']) for u in r['unported']]
        L.append('\n</details>\n')
    # tests
    tf = [f for f in files if f['kind'] == 'test']
    if tf:
        pt = [f for f in tf if f['class'] != 'added']
        dropped = sum(len(f['tests_dropped']) for f in pt)
        added_t = sum(len(f['tests_added']) for f in tf)
        L.append('## Tests\n')
        L.append('%d test files: %d unchanged/mechanical, %d changed, %d new. Test methods dropped from ported files: %d; test methods added: %d. '
                 'Old test files not ported: %d.\n' % (
                     len(tf), sum(1 for f in pt if f['class'] in ('unchanged', 'mechanical', 'comments-only')),
                     sum(1 for f in pt if f['class'] == 'residue'), len(tf) - len(pt), dropped, added_t,
                     sum(1 for u in r['unported'] if u['kind'] == 'test')))
    dm = [(f['rel'], f['methods_dropped']) for f in files if f['class'] != 'added' and f['methods_dropped'] and f['kind'] == 'main']
    if dm:
        L.append('## Dropped methods (declared in the original, absent in the port; best effort, name based)\n')
        L += ['- `%s`: %s' % (rel, ', '.join('`%s`' % x for x in ms)) for rel, ms in dm]
        L.append('')
    return '\n'.join(L)


if __name__ == '__main__':
    main()
