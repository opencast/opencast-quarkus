"""Area info: system, version, service-registry and organization endpoints (read-only)."""
import os
import re
import sys
from lib import S, obs, JSON

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "tools"))
import oldopencast

OC = oldopencast.path()


def shipped_workflow_ids():
    """ids of the workflows shipped in etc/workflows (read-only source of the 'shipped workflows' corpus part)."""
    import glob
    import os
    ids = []
    for f in sorted(glob.glob(os.path.join(OC, "etc/workflows/*.yaml"))):
        m = re.search(r"^id:\s*(\S+)", open(f, encoding="utf-8").read(), re.M)
        if m:
            ids.append(m.group(1))
    return ids


def build():
    s = S("info", "info-system", "System and version endpoints: /info, /sysinfo, /api root, version, organization, me. Read-only.", ["read-only", "external-api"])
    for i, p in [("info-me", "/info/me.json"), ("info-components", "/info/components.json"), ("info-health", "/info/health"),
                 ("sysinfo-version", "/sysinfo/bundles/version"), ("api-root", "/api"), ("api-version", "/api/version"),
                 ("api-version-default", "/api/version/default"), ("api-me", "/api/info/me"), ("api-me-roles", "/api/info/me/roles"),
                 ("api-org", "/api/info/organization"), ("api-org-props", "/api/info/organization/properties"),
                 ("api-org-engageui", "/api/info/organization/properties/engageuiurl"),
                 ("admin-ng-version", "/admin-ng/oc-version/version.json"), ("tobira-version", "/tobira/version"),
                 ("files-baseuri", "/files/baseUri")]:
        # the latest release number is read from api.github.com by the reference: it changes with every release, so only status and type are compared
        extra = {"observe": {"headers": ["Content-Type"], "body": "none"}} if i == "admin-ng-version" else {}
        s.get(i, p, accept="*/*" if p.endswith(("baseUri", "health")) else "application/json", **extra)
    s.get("api-wrong-version", "/api/version", headers={"Accept": "application/v9.9.9+json"}, accept=None, expect=[200, 400, 404, 406])
    s.get("api-versioned-accept", "/api/events", headers={"Accept": "application/v1.0.0+json"}, accept=None, expect=[200, 400, 404, 406],
          observe={"headers": ["Content-Type"], "body": "none"}, query={"limit": "1"})
    s.get("api-unknown", "/api/does-not-exist", expect=[404], observe=obs(()))

    s = S("info", "info-service-registry", "Service registry listings and health. Statistic fields that depend on how many jobs ran are dropped.", ["read-only", "serviceregistry"])
    s.rule("svcreg-volatile", "json-drop", "Per-service statistics (running/queued jobs, mean times) and host load depend on earlier traffic.",
           paths=["**.warning_state_trigger", "**.error_state_trigger", "**.meanRunTime", "**.meanQueueTime", "**.runningJobs", "**.queuedJobs", "**.systemLoad", "**.maxLoad", "**.cores", "**.memory", "**.freeSpace",
                  "**.lastHeartbeat", "**.online", "**.active", "**.maintenance", "**.vmName"])
    s.rule("svcreg-volatile-xml", "xml-drop", "Same fields in the XML representation.", elements=["warning_state_trigger", "error_state_trigger", "meanRunTime", "meanQueueTime", "runningJobs", "queuedJobs", "systemLoad", "maxLoad", "cores", "memory", "freeSpace", "lastHeartbeat", "online", "active", "maintenance", "vmName"])
    s.rule("svcreg-order", "json-sort", "The registered services come in hash order of a set.", paths=["services.service"], by=["type", "path"])
    s.rule("svcreg-order-xml", "xml-sort", "Same in XML.", elements=["services"])
    s.get("services-json", "/services/services.json")
    s.get("services-xml", "/services/services.xml", accept="*/*")
    s.get("services-health-json", "/services/health.json")
    s.get("services-health-xml", "/services/health.xml", accept="*/*")
    s.get("services-available-missing-type", "/services/available.json", expect=[400], observe=obs())
    s.get("admin-services", "/admin-ng/services/services.json")
    s.get("admin-servers", "/admin-ng/server/servers.json")
    s.get("components", "/admin-ng/resources/components.json")
    s.get("metrics", "/metrics", accept="*/*", observe={"headers": ["Content-Type"], "body": "none"})
    s.get("files-storage", "/files/storage", observe=obs(select=["*"]) if False else {"headers": ["Content-Type"], "body": "none"})

    s = S("info", "info-workflow-definitions", "All shipped workflow definitions (etc/workflows) through the External API (list, per id, with operations and configuration panel) and the legacy workflow service.", ["read-only", "workflow", "shipped-workflows"])
    s.rule("state-mappings-order", "json-sort", "state-mappings of a workflow definition are a set (running / failing order differs between starts).", paths=["**.state-mappings.state-mapping", "**.state_mappings", "**.state-mappings"], by=["state"])
    s.rule("state-mappings-order-xml", "xml-sort", "Same in the XML representation.", elements=["state-mappings"])
    s.get("list", "/api/workflow-definitions")
    s.get("list-filtered-tag", "/api/workflow-definitions", query={"filter": "tag:upload", "sort": "title:ASC"})
    s.get("list-paged", "/api/workflow-definitions", query={"limit": "3", "offset": "2"})
    s.get("legacy-list-json", "/workflow/definitions.json")
    s.get("legacy-list-xml", "/workflow/definitions.xml", accept="*/*")
    for wid in shipped_workflow_ids():
        s.get("api-" + wid, "/api/workflow-definitions/" + wid, query={"withoperations": "true", "withconfigurationpanel": "true"})
    s.get("api-unknown-id", "/api/workflow-definitions/does-not-exist", expect=[404], observe=obs(()))
    s.get("legacy-one-json", "/workflow/definition/fast.json", expect=[200, 404])
    s.get("legacy-one-xml", "/workflow/definition/fast.xml", accept="*/*", expect=[200, 404])
    s.get("admin-new-processing", "/admin-ng/event/new/processing")
    s.get("admin-new-processing-tags", "/admin-ng/event/new/processing", query={"tags": "upload"})
    s.get("admin-tasks-processing", "/admin-ng/tasks/processing.json", query={"tags": "archive"})
    s.get("admin-tasks-processing-delete", "/admin-ng/tasks/processing.json", query={"tags": "delete"})
