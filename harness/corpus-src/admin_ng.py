"""Area admin-ng: the Admin UI backend (/admin-ng/**): resources/lists, users, groups, ACLs, themes, user settings, playlists, statistics, tasks."""
import json
from lib import S, obs, JSON, part, jpart, regex_id, UUID_RX, ADMIN_ACL, API_ACL

TEXT = {"headers": ["Content-Type"], "body": "text"}
NOBODY = {"body": "none"}
PROVIDERS = ["SERVICES.STATUS", "EVENTS.PUBLISHER", "ROLES", "USERS.ROLE.ONLY", "EVENTS.IS_PUBLISHED", "EVENTS.PRESENTERS_BIBLIOGRAPHIC", "SERIES.WRITE_ONLY",
             "EVENTS.SUBJECT", "JOBS.STATUS", "SERIES.TITLE_EXTENDED", "GROUPS.DESCRIPTION", "PUBLICATION.CHANNELS", "USERS.NAME.AND.USERNAME", "THEMES.NAME", "LICENSES",
             "ACL.ID", "SERVERS", "SERVERS.STATUS", "EVENTS.CONTRIBUTORS", "USERS.EMAIL.ONLY", "STATS", "YES", "ACL.NAME", "CONTRIBUTORS.NAMES.TO.USERNAMES",
             "SERIES.CONTRIBUTORS", "LANGUAGES", "EVENTS.STATUS", "THEMES", "EVENTS.COMMENTS", "PLAYLISTS.CREATORS", "ACL.DEFAULTS", "USERS.USERNAME", "SERVICES.NAME",
             "CONTRIBUTORS", "USERS.NAME.AND.EMAIL", "SERVERS.HOSTNAME", "SERVICES", "SERIES.ORGANIZERS", "NO", "USERS.USERDIRECTORY.ONLY", "ACL.ACTIONS", "EVENTS",
             "EVENTS.NEEDS_CUTTING", "CONTRIBUTORS.USERNAMES", "JOBS.WORKFLOW", "YES_NO", "SERVERS.NODE_NAME", "EVENTS.LOCATION", "SERIES", "ACL", "GROUPS", "JOBS",
             "ROLES.TARGET.USER", "comments_resolution", "USERS.NAME", "USERS.EMAIL", "USERS.NAME.ONLY", "eventUploadAssetOptions", "EVENTS.PRESENTERS_TECHNICAL",
             "GROUPS.NAME", "ROLES.TARGET.ACL", "AGENTS.STATUS", "eventCommentReasons", "THEMES.DESCRIPTION", "GROUPS.ROLE.ONLY", "comments_reason", "EVENTS.PROGRESS",
             "AGENTS.NAME"]
# list providers whose content depends on the data other scenarios created or on the node (compared structurally only: status code and content type)
STATE_DEPENDENT = {"SERVICES.STATUS", "SERVICES", "SERVICES.NAME", "SERVERS", "SERVERS.STATUS", "SERVERS.HOSTNAME", "SERVERS.NODE_NAME", "JOBS", "JOBS.STATUS", "JOBS.WORKFLOW",
                   "EVENTS", "EVENTS.PUBLISHER", "EVENTS.SUBJECT", "EVENTS.CONTRIBUTORS", "EVENTS.PRESENTERS_BIBLIOGRAPHIC", "EVENTS.PRESENTERS_TECHNICAL", "EVENTS.LOCATION",
                   "SERIES", "SERIES.WRITE_ONLY", "SERIES.TITLE_EXTENDED", "SERIES.CONTRIBUTORS", "SERIES.ORGANIZERS", "CONTRIBUTORS", "CONTRIBUTORS.USERNAMES",
                   "CONTRIBUTORS.NAMES.TO.USERNAMES", "USERS.NAME.AND.USERNAME", "USERS.NAME", "USERS.EMAIL", "USERS.NAME.ONLY", "USERS.EMAIL.ONLY", "USERS.NAME.AND.EMAIL",
                   "USERS.USERNAME", "USERS.ROLE.ONLY", "USERS.USERDIRECTORY.ONLY", "ROLES", "ROLES.TARGET.USER", "ROLES.TARGET.ACL", "GROUPS", "GROUPS.NAME",
                   "GROUPS.DESCRIPTION", "GROUPS.ROLE.ONLY", "ACL", "ACL.ID", "ACL.NAME", "THEMES", "THEMES.NAME", "THEMES.DESCRIPTION", "AGENTS.NAME", "AGENTS.STATUS",
                   "PLAYLISTS.CREATORS", "EVENTS.COMMENTS", "ACL.DEFAULTS"}


def build():
    startup()
    resources()
    users()
    groups()
    acls()
    themes()
    settings()
    playlists_admin()


def resources():
    s = S("admin-ng", "adminng-resource-lists", "Every list provider through /admin-ng/resources/<name>.json and /api/listproviders/<name>.json (static lists compared fully; "
          "lists that depend on stored data compared by status and type only), plus the table filter definitions of every Admin UI page.", ["admin-ui", "read-only", "external-api"])
    s.get("providers-list", "/admin-ng/resources/providers.json", observe=obs(("Content-Type",)))
    s.d["steps"][-1]["observe"]["body"] = "none"
    s.get("providers-list-set", "/admin-ng/resources/providers.json", observe=obs(("Content-Type",), select=["[0]"]) if False else {"body": "none"})
    for p in PROVIDERS:
        o = {"headers": ["Content-Type"], "body": "none"} if p in STATE_DEPENDENT else obs()
        s.get("res-" + p, "/admin-ng/resources/%s.json" % p, observe=o, expect=[200, 500])
    for p in ["LANGUAGES", "LICENSES", "YES_NO", "ACL.ACTIONS", "PUBLICATION.CHANNELS", "STATS", "eventCommentReasons", "comments_resolution"]:
        s.get("api-" + p, "/api/listproviders/%s.json" % p, expect=[200, 500])
    s.get("api-unknown", "/api/listproviders/NOPE.json", expect=[404], observe=obs(()))
    s.get("res-unknown", "/admin-ng/resources/NOPE.json", expect=[404, 200], observe=obs(()))
    s.get("api-providers", "/api/listproviders/providers.json", observe=obs(("Content-Type",), body="none"))
    s.get("res-limit-offset", "/admin-ng/resources/LANGUAGES.json", query={"limit": "3", "offset": "2"})
    s.get("api-filter-limit", "/api/listproviders/LANGUAGES.json", query={"limit": "3", "offset": "2", "filter": "name:ger"}, expect=[200, 400])
    for r in ["events", "series", "recordings", "jobs", "services", "users", "groups", "acls", "themes", "servers", "playlists"]:
        s.get("filters-" + r, "/admin-ng/resources/%s/filters.json" % r, observe={"headers": ["Content-Type"], "body": "none"})   # option lists contain every agent / group / contributor that exists


def users():
    s = S("admin-ng", "adminng-users-lifecycle", "Admin UI user management: create (urlencoded), read, update, list filtered, roles lookup, delete; own settings (PUT /users/self).", ["admin-ui", "crud", "users"])
    s.d["vars"]["uname"] = {"gen": "hex8", "id": True}
    s.d["vars"]["uname"]["value"] = None
    u = "u${uname}"
    s.step("create", "POST", "/admin-ng/users", form={"username": u, "password": "secret-${uname}", "name": "Harness User", "email": "h@example.org",
                                                        "roles": json.dumps([{"name": "ROLE_USER_HARNESS", "type": "INTERNAL"}, {"name": "ROLE_API_SERIES_VIEW", "type": "INTERNAL"}])},
           expect=[200, 201], observe={"body": "auto"})
    s.get("get", "/admin-ng/users/%s.json" % u)
    s.rule("user-manageable", "json-drop", "Whether the admin account is a manageable (database) user depends on how far start-up provisioning has got.", paths=["**.manageable"])
    s.get("list-by-name", "/admin-ng/users/users.json", query={"filter": "name:Harness User,role:ROLE_USER_HARNESS", "sort": "name:ASC", "limit": "10", "offset": "0"})
    s.get("list-by-text", "/admin-ng/users/users.json", query={"filter": "textFilter:%s" % u})
    s.get("list-by-provider", "/admin-ng/users/users.json", query={"filter": "provider:opencast", "limit": "2", "sort": "username:DESC"})
    s.get("usersforroles", "/admin-ng/users/usersforroles.json", query={"roles": json.dumps(["ROLE_ADMIN", "ROLE_USER_HARNESS"])})
    s.get("roles-search", "/admin-ng/acl/roles.json", query={"query": "ROLE_USER_HARNESS", "limit": "5", "offset": "0", "target": "USER"})
    s.step("create-duplicate", "POST", "/admin-ng/users", form={"username": u, "password": "x", "name": "dup"}, expect=[409, 400, 200, 201], observe={"body": "auto"})
    s.step("update", "PUT", "/admin-ng/users/%s.json" % u, form={"name": "Harness User 2", "email": "h2@example.org", "password": "new-secret",
                                                                   "roles": json.dumps([{"name": "ROLE_USER_HARNESS_2", "type": "INTERNAL"}])}, expect=[200, 204], observe={"body": "auto"})
    s.get("get-after-update", "/admin-ng/users/%s.json" % u)
    s.get("api-roles-me", "/api/info/me/roles")
    s.step("delete", "DELETE", "/admin-ng/users/%s.json" % u, expect=[200, 204], observe=NOBODY)
    s.get("get-after-delete", "/admin-ng/users/%s.json" % u, expect=404, observe=obs(()))
    s.step("delete-again", "DELETE", "/admin-ng/users/%s.json" % u, expect=404, observe=obs(()))


def groups():
    s = S("admin-ng", "adminng-groups-lifecycle", "Admin UI groups and the External API groups: create, read, update, members, delete.", ["admin-ui", "external-api", "crud", "groups"])
    s.d["vars"]["gname"] = {"gen": "hex8", "id": True}
    g = "g${gname}"
    s.step("create", "POST", "/admin-ng/groups", form={"name": g, "description": "Harness group", "roles": "ROLE_A,ROLE_B", "users": ""}, expect=[200, 201], observe=obs())
    s.get("list", "/admin-ng/groups/groups.json", query={"filter": "textFilter:%s" % g})
    s.get("list-sorted", "/admin-ng/groups/groups.json", query={"sort": "name:DESC", "limit": "1", "filter": "name:%s" % g}, observe={"headers": ["Content-Type"], "body": "none"})   # system groups appear a little after start-up
    s.step("create-dup", "POST", "/admin-ng/groups", form={"name": g, "description": "dup", "roles": "", "users": ""}, expect=[409, 400, 200, 201], observe=obs())
    s.step("api-list", "GET", "/api/groups", headers=JSON, query={"filter": "name:%s" % g}, observe={"headers": ["Content-Type"], "body": "none"})
    s.get("get-admin", "/admin-ng/groups/%s" % g)
    s.step("update", "PUT", "/admin-ng/groups/%s" % g, form={"name": g, "description": "Changed", "roles": "ROLE_A", "users": ""}, expect=[200, 204], observe=obs())
    s.get("get-after-update", "/admin-ng/groups/%s" % g)
    s.step("api-get", "GET", "/api/groups/%s" % g, headers=JSON, observe=obs())
    s.step("api-create", "POST", "/api/groups", headers=JSON, form={"name": g + "api", "description": "via api", "roles": "ROLE_C", "members": "admin"}, expect=[201, 200, 400, 409], observe=obs())
    s.step("api-get-created", "GET", "/api/groups/%sapi" % g, headers=JSON, expect=[200, 404], observe=obs())
    s.step("api-add-member", "POST", "/api/groups/%sapi/members" % g, headers=JSON, form={"member": "opencast_system_account"}, expect=[200, 404, 409, 400], observe=obs())
    s.step("api-update", "PUT", "/api/groups/%sapi" % g, headers=JSON, form={"name": g + "api", "description": "changed", "roles": "ROLE_D"}, expect=[200, 404], observe=obs())
    s.step("api-remove-member", "DELETE", "/api/groups/%sapi/members/opencast_system_account" % g, headers=JSON, expect=[200, 404], observe=obs())
    s.step("api-delete", "DELETE", "/api/groups/%sapi" % g, headers=JSON, expect=[200, 204, 404], observe=obs())
    s.step("delete", "DELETE", "/admin-ng/groups/%s" % g, expect=[200, 204], observe=obs())
    s.get("get-after-delete", "/admin-ng/groups/%s" % g, expect=404, observe=obs(()))


def acls():
    s = S("admin-ng", "adminng-acls-lifecycle", "Managed ACLs through the Admin UI (create, read, update, delete, list) and the authorization-manager endpoint.", ["admin-ui", "crud", "acl"])
    s.d["vars"]["aname"] = {"gen": "hex8", "id": True}
    n = "acl-${aname}"
    acl = {"acl": {"ace": [{"action": "read", "allow": True, "role": "ROLE_ADMIN"}, {"action": "write", "allow": True, "role": "ROLE_ADMIN"},
                           {"action": "read", "allow": True, "role": "ROLE_USER_HARNESS"}]}}
    s.rule("acl-row-ids", "json-epoch", "Database ids of managed ACLs (sequence values), including the three default ACLs in the list.", paths=["results[*].id", "id"])
    s.step("create", "POST", "/admin-ng/acl", form={"name": n, "acl": json.dumps(acl)}, expect=[200, 201], observe=obs())
    s.get("list", "/admin-ng/acl/acls.json", query={"filter": "name:%s" % n}, desc="The name filter is ignored by the reference (all ACLs come back); only textFilter works.")
    s.get("list-text", "/admin-ng/acl/acls.json", query={"filter": "textFilter:%s" % n, "sort": "name:ASC", "limit": "5", "offset": "0"})
    s.get("by-name", "/admin-ng/acl/acl/%s" % n, expect=[200, 404])
    s.get("roles", "/admin-ng/acl/roles.json", query={"query": "ROLE_ADM", "limit": "5"})
    s.step("create-dup", "POST", "/admin-ng/acl", form={"name": n, "acl": json.dumps(acl)}, expect=[409, 400, 200, 201], observe=obs())
    s.step("create-bad", "POST", "/admin-ng/acl", form={"name": "", "acl": "not json"}, expect=[400, 500], observe=obs(()))
    # numeric id is generated by the database: read it from the list
    s.step("find-id", "GET", "/admin-ng/acl/acls.json", headers=JSON, query={"filter": "name:%s" % n}, capture={"acl_id": {"json": "results[0].id", "kind": "id"}})
    s.get("get", "/admin-ng/acl/${acl_id}")
    s.get("manager-get", "/acl-manager/acl/${acl_id}", expect=[200, 404])
    s.step("update", "PUT", "/admin-ng/acl/${acl_id}", form={"name": n, "acl": json.dumps({"acl": {"ace": [{"action": "read", "allow": True, "role": "ROLE_ADMIN"}]}})}, expect=[200, 204], observe=obs())
    s.get("get-after-update", "/admin-ng/acl/${acl_id}")
    s.step("delete", "DELETE", "/admin-ng/acl/${acl_id}", expect=[200, 204], observe=NOBODY)
    s.get("get-after-delete", "/admin-ng/acl/${acl_id}", expect=404, observe=obs(()))


def themes():
    s = S("admin-ng", "adminng-themes-lifecycle", "Themes: create, list, read, usage, update, delete, and attach to a series.", ["admin-ui", "crud", "themes"])
    s.d["vars"]["tname"] = {"gen": "hex8", "id": True}
    n = "theme-${tname}"
    s.step("create", "POST", "/admin-ng/themes", form={"name": n, "description": "Harness theme", "bumperActive": "false", "trailerActive": "false", "titleSlideActive": "false",
                                                        "licenseSlideActive": "false", "watermarkActive": "false"}, expect=[200, 201, 400], observe=obs())
    s.step("find-id", "GET", "/admin-ng/themes/themes.json", headers=JSON, query={"filter": "name:%s" % n}, capture={"theme_id": {"json": "results[0].id", "kind": "id", "optional": True}})
    s.get("list", "/admin-ng/themes/themes.json", query={"filter": "textFilter:%s" % n})
    s.get("get", "/admin-ng/themes/${theme_id}.json", expect=[200, 404])
    s.get("usage", "/admin-ng/themes/${theme_id}/usage.json", expect=[200, 404])
    s.step("update", "PUT", "/admin-ng/themes/${theme_id}", form={"name": n, "description": "Changed", "bumperActive": "false", "trailerActive": "false", "titleSlideActive": "false",
                                                                   "licenseSlideActive": "false", "watermarkActive": "false"}, expect=[200, 204, 404], observe=obs())
    s.get("get-after", "/admin-ng/themes/${theme_id}.json", expect=[200, 404])
    s.step("series-create", "POST", "/api/series", headers=JSON, expect=201, capture={"series_id": {"json": "identifier", "kind": "id"}},
           multipart=[jpart("metadata", [{"flavor": "dublincore/series", "fields": [{"id": "title", "value": "Themed ${tname}"}]}]), jpart("acl", API_ACL), part("theme", "${theme_id}")])
    s.get("series-theme", "/admin-ng/series/${series_id}/theme.json")
    s.step("series-theme-put", "PUT", "/admin-ng/series/${series_id}/theme", form={"themeId": "${theme_id}"}, expect=[200, 204, 400], observe=obs())
    s.get("series-theme-after", "/admin-ng/series/${series_id}/theme.json")
    s.get("usage-after", "/admin-ng/themes/${theme_id}/usage.json", expect=[200, 404])
    s.step("series-delete", "DELETE", "/api/series/${series_id}", headers=JSON, expect=[200, 204])
    s.step("delete", "DELETE", "/admin-ng/themes/${theme_id}", expect=[200, 204, 404], observe=obs())
    s.get("get-after-delete", "/admin-ng/themes/${theme_id}.json", expect=404, observe=obs(()))


def settings():
    s = S("admin-ng", "adminng-user-settings", "Per-user Admin UI settings: add, list, change, delete.", ["admin-ui", "crud"])
    s.get("list-initial", "/admin-ng/user-settings/settings.json")
    s.step("add", "POST", "/admin-ng/user-settings/setting", form={"key": "harness.setting", "value": "one"}, expect=[200, 201, 204], observe=obs())
    s.step("find", "GET", "/admin-ng/user-settings/settings.json", headers=JSON, capture={"setting_id": {"json": "results[0].id", "kind": "id"}}, observe=obs())
    s.step("change", "PUT", "/admin-ng/user-settings/setting/${setting_id}", form={"key": "harness.setting", "value": "two"}, expect=[200, 204], observe=obs())
    s.get("list-after", "/admin-ng/user-settings/settings.json")
    s.step("delete", "DELETE", "/admin-ng/user-settings/setting/${setting_id}", expect=[200, 204], observe=obs())
    s.get("list-final", "/admin-ng/user-settings/settings.json")
    s.step("me-self", "PUT", "/admin-ng/users/self", form={"name": "Administrator", "email": "example@opencast.org"}, expect=[200, 204, 400, 403, 404], observe={"body": "none"}) if False else None


def playlists_admin():
    s = S("admin-ng", "playlists-admin-lifecycle", "Playlists through the Admin UI endpoints: create (urlencoded JSON), list, read, update, entries, delete; and through the playlist service.", ["admin-ui", "crud", "playlists"])
    s.d["vars"]["ptitle"] = {"gen": "hex8", "id": True}
    s.rule("playlist-updated-ms", "json-epoch", "Playlist 'updated' is the wall-clock time of the last change (epoch milliseconds).", paths=["**.updated"])
    s.rule("playlist-updated-xml", "regex", "Same value inside the XML representation.", pattern="(?<=>)1[0-9]{12}(?=<)", replace="<epoch-ms>", fields=["$xml"])
    s.rule("playlist-ace-ids", "json-drop", "Database ids of the playlist's access control entries (sequence values) differ between runs and systems.", paths=["**.accessControlEntries[*].id"])
    pl = {"title": "Playlist ${ptitle}", "description": "d", "creator": "Harness", "entries": [],
          "accessControlEntries": [{"allow": True, "role": "ROLE_ADMIN", "action": "read"}, {"allow": True, "role": "ROLE_ADMIN", "action": "write"}]}
    s.step("create", "POST", "/admin-ng/playlists", form={"playlist": json.dumps(pl)}, expect=[200, 201], observe=obs(), capture={"playlist_id": {"json": "id", "kind": "id", "optional": True}})
    s.get("list", "/admin-ng/playlists", query={"filter": "textFilter:${ptitle}", "limit": "10", "offset": "0", "sort": "title:ASC"})
    s.get("get", "/admin-ng/playlists/${playlist_id}")
    pl["description"] = "changed"
    s.step("update", "PUT", "/admin-ng/playlists/${playlist_id}", form={"playlist": json.dumps(pl)}, expect=[200, 204], observe=obs())
    s.get("get-after", "/admin-ng/playlists/${playlist_id}")
    s.get("service-list", "/playlists/playlists.json")
    s.get("service-get", "/playlists/${playlist_id}.json")
    s.get("service-get-xml", "/playlists/${playlist_id}.xml", accept="*/*", observe={"headers": ["Content-Type"], "body": "xml"})
    s.get("api-get", "/api/playlists/${playlist_id}", expect=[200, 404])
    s.get("api-list", "/api/playlists", query={"limit": "5"}, observe={"headers": ["Content-Type"], "body": "none"})
    s.step("delete", "DELETE", "/admin-ng/playlists/${playlist_id}", expect=[200, 204], observe=obs())
    s.get("get-after-delete", "/admin-ng/playlists/${playlist_id}", expect=404, observe=obs(()))


def startup():
    s = S("admin-ng", "adminng-00-wait-for-startup", "Run first: waits until the system has finished its start-up provisioning (the three default managed ACLs are created about 45 s after the container is up, "
          "well after /info/me.json answers), so that recording and replay start from the same state.", ["startup"])
    s.step("wait-default-acls", "GET", "/admin-ng/acl/acls.json", headers=JSON, desc="private / public / authenticated",
           poll={"until": {"json": "total", "matches": "^([3-9]|[1-9][0-9]+)$"}, "timeout_s": 300, "interval_s": 3}, observe=None)
    s.step("wait-api", "GET", "/api/version", headers=JSON, poll={"until": {"json": "default", "exists": True}, "timeout_s": 120, "interval_s": 3}, observe=None)
    s.get("default-acls", "/admin-ng/acl/acls.json", query={"sort": "name:ASC"}, observe={"headers": ["Content-Type"], "body": "none"})
    s.get("version", "/api/version/default")
