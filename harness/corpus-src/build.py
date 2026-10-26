#!/usr/bin/env python3
"""Regenerate harness/corpus/<area>/*.json from the area modules (the JSON files are generated; edit these sources).
Usage: python3 -I corpus-src/build.py [area ...]"""
import importlib
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import lib

AREAS = ["static", "info", "admin_ng", "events_admin", "api_events", "scheduler", "scheduler_legacy", "ingest", "publish", "workflow", "search", "series", "acl", "api_events", "scheduler", "ingest", "publish", "ingest", "publish", "workflow", "scheduler", "ingest", "publish", "search", "misc", "misc2", "ui_routes"]

if __name__ == "__main__":
    want = sys.argv[1:] or AREAS
    for a in want:
        if os.path.exists(os.path.join(os.path.dirname(os.path.abspath(__file__)), a + ".py")):
            importlib.import_module(a).build()
    for s in lib.ALL:
        s.save()
    print("%d scenarios" % len(lib.ALL))
