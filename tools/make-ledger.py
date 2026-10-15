#!/usr/bin/env python3
"""Generate ledger/modules.csv from the Opencast source tree.

Usage: python3 -I tools/make-ledger.py <path-to-opencast> [ledger.csv]

Re-running keeps the human-edited columns (action, status, owner, notes) of
modules that already exist in the ledger; the measured columns are refreshed.
"""
import csv, os, re, sys, xml.etree.ElementTree as ET

NS = {'m': 'http://maven.apache.org/POM/4.0.0'}
root = sys.argv[1]
out = sys.argv[2] if len(sys.argv) > 2 else os.path.join(os.path.dirname(__file__), '..', 'ledger', 'modules.csv')
mods_dir = os.path.join(root, 'modules')

# Initial, PROPOSED actions. Humans review and edit the CSV; this only seeds it.
DROP = {  # replaced by Quarkus itself or build-only
    'plugin-manager': 'Karaf feature manager',
    'db': 'replaced by Quarkus datasource (Agroal)',
    'metrics-exporter': 'replaced by Micrometer/Prometheus',
    'runtime-info-openapi-ui': 'replaced by quarkus-smallrye-openapi',
    'rest-test-environment': 'replaced by @QuarkusTest',
    'jacoco-reports': 'build-only',
}
DEFER = {  # authentication / identity layer: rewritten later (OIDC, Basic, Digest)
    'security-aai': '', 'security-cas': '', 'security-cas-client-wrapper': '', 'security-jwt': '',
    'security-ldap': '', 'security-lti': '', 'security-shibboleth': '',
    'userdirectory-ldap': '', 'userdirectory-brightspace': '', 'userdirectory-canvas': '',
    'userdirectory-moodle': '', 'userdirectory-sakai': '', 'userdirectory-studip': '',
}
UI = {'admin', 'editor', 'studio', 'static', 'redirect', 'engage-ui', 'engage-paella-player-8',
      'graphql-ui', 'runtime-info-ui', 'lti'}

def kind(m):
    for s in ('workflowoperation', 'remote', 'api', 'impl', 'ffmpeg'):
        if m.endswith('-' + s):
            return s
    return 'other'

existing = {}
if os.path.exists(out):
    for r in csv.DictReader(open(out)):
        existing[r['module']] = r

mods, art = {}, {}
for m in sorted(os.listdir(mods_dir)):
    p = os.path.join(mods_dir, m, 'pom.xml')
    if not os.path.exists(p):
        continue
    r = ET.parse(p).getroot()
    a = r.find('m:artifactId', NS).text
    deps = set()
    for d in r.findall('m:dependencies/m:dependency', NS):
        g = d.find('m:groupId', NS).text
        s = d.find('m:scope', NS)
        if (g.startswith('org.opencastproject') or g == '${project.groupId}') and (s is None or s.text != 'test'):
            deps.add(d.find('m:artifactId', NS).text)
    mods[m] = deps
    art[a] = m

graph = {m: {art[d] for d in ds if d in art} for m, ds in mods.items()}
level = {}
def lv(m, stack=()):
    if m in level: return level[m]
    if m in stack: return 0
    level[m] = 1 + max([lv(d, stack + (m,)) for d in graph[m]] or [-1])
    return level[m]
for m in graph: lv(m)

def scan(m):
    n = dict(loc=0, files=0, tests=0, ds=0, osgi=0, cfg=0, javax=0, paths=0, entities=0)
    for base, _, fs in os.walk(os.path.join(mods_dir, m, 'src')):
        for f in fs:
            if not f.endswith('.java'): continue
            t = open(os.path.join(base, f), errors='ignore').read()
            if '/src/test/' in base + '/':
                n['tests'] += 1
                continue
            n['files'] += 1; n['loc'] += t.count('\n')
            if 'org.osgi.service.component' in t: n['ds'] += 1
            if re.search(r'org\.osgi\.framework|ServiceTracker|BundleContext|ComponentContext', t): n['osgi'] += 1
            if re.search(r'ManagedService|ConfigurationAdmin|@Designate|org\.osgi\.service\.cm', t): n['cfg'] += 1
            if re.search(r'import javax\.(servlet|ws|persistence|xml\.bind|mail|annotation|inject|activation)', t): n['javax'] += 1
            if '@Path(' in t: n['paths'] += 1
            if '@Entity' in t: n['entities'] += 1
    return n

cols = ['module', 'kind', 'layer', 'loc', 'main_files', 'test_files', 'ds_files', 'osgi_api_files', 'config_files',
        'javax_files', 'rest_resources', 'jpa_entities', 'internal_deps', 'action', 'status', 'owner', 'notes']
rows = []
for m in sorted(graph, key=lambda x: (level[x], x)):
    n = scan(m)
    if m in DROP: action, note = 'drop', DROP[m]
    elif m in DEFER: action, note = 'defer', 'auth/identity layer, rewritten later'
    elif m in UI: action, note = 'ui-assets', 'packaging/serving decision, not a code port'
    elif n['ds'] == 0 and n['osgi'] == 0 and n['cfg'] == 0: action, note = 'copy', 'no OSGi usage: jakarta rename only'
    else: action, note = 'adapt', 'keep logic, replace OSGi wiring'
    row = dict(module=m, kind=kind(m), layer=level[m], loc=n['loc'], main_files=n['files'], test_files=n['tests'],
               ds_files=n['ds'], osgi_api_files=n['osgi'], config_files=n['cfg'], javax_files=n['javax'],
               rest_resources=n['paths'], jpa_entities=n['entities'], internal_deps=' '.join(sorted(graph[m])),
               action=action + '?', status='todo', owner='', notes=note)  # trailing ? = proposed, not reviewed
    if m in existing:
        for c in ('action', 'status', 'owner', 'notes'):
            row[c] = existing[m][c]
    rows.append(row)

os.makedirs(os.path.dirname(os.path.abspath(out)), exist_ok=True)
with open(out, 'w', newline='') as f:
    w = csv.DictWriter(f, cols); w.writeheader(); w.writerows(rows)
print(f'{len(rows)} modules written to {out}')
