#!/usr/bin/env python3
"""Compares ledger/modules.csv with the skeleton: which old modules have a ported module in the reactor.

A ledger row is expected to be `done-unreviewed` (or `done`) when a module of skeleton/pom.xml's <modules> list stands
for it, and not to claim that status otherwise. The mapping from new to old modules is tools/port-map.csv (`module`
rows); a module that is not listed there stands for the old module of the same name.

    python3 -I tools/check-ledger.py            report drift, exit 1 if there is any
    python3 -I tools/check-ledger.py --write    set the status of ported rows to done-unreviewed and clear their owner

Run it from the repository root (the orchestrator does so at every merge, see AGENTS.md "Merging a session").
"""
import csv
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LEDGER = ROOT / 'ledger' / 'modules.csv'
POM = ROOT / 'skeleton' / 'pom.xml'
PORT_MAP = ROOT / 'tools' / 'port-map.csv'

# port-map.csv names old modules as pairing hints only, not as ported by that module
HINT_ONLY = {'workflow-definition-impl'}
DONE = ('done-unreviewed', 'done')


def reactor_modules():
    text = POM.read_text()
    text = re.sub(r'<!--.*?-->', '', text, flags=re.S)  # commented-out modules are not in the reactor
    return re.findall(r'<module>modules/([^<]+)</module>', text)


def port_map():
    rows = [l for l in PORT_MAP.read_text().splitlines() if l.strip() and not l.startswith('#')]
    return {r[1]: r[2].split() for r in csv.reader(rows) if r and r[0] == 'module'}


def main():
    write = '--write' in sys.argv[1:]
    eol = '\r\n' if b'\r\n' in LEDGER.read_bytes()[:4096] else '\n'  # keep the line endings of the file
    with LEDGER.open(newline='') as f:
        reader = csv.DictReader(f)
        fields = reader.fieldnames
        rows = list(reader)
    known = {r['module'] for r in rows}
    mapping = port_map()
    ported = set()
    for module in reactor_modules():
        if module in HINT_ONLY:
            continue
        for old in mapping.get(module, [module]):
            if old in known:
                ported.add(old)

    missing, stale = [], []
    for r in rows:
        if r['module'] in ported and r['status'] not in DONE:
            missing.append(r)
        elif r['module'] not in ported and r['status'] in DONE:
            stale.append(r)

    for r in missing:
        print(f"ported but status is {r['status']!r}: {r['module']}")
    for r in stale:
        print(f"status {r['status']!r} but no module of the reactor stands for it: {r['module']}")
    print(f"{len(ported)} ledger modules are ported, {len(missing)} with the wrong status, {len(stale)} stale claims")

    if write and missing:
        for r in missing:
            r['status'] = 'done-unreviewed'
            r['owner'] = ''
        with LEDGER.open('w', newline='') as f:
            writer = csv.DictWriter(f, fieldnames=fields, lineterminator=eol)
            writer.writeheader()
            writer.writerows(rows)
        print(f"updated {len(missing)} rows")
        return 0
    return 1 if (missing or stale) else 0


if __name__ == '__main__':
    sys.exit(main())
