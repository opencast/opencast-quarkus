"""Area static: UI entry pages, redirects, static resources, docs, service documentation pages."""
from lib import S, obs

STATUS_ONLY = {"headers": ["Location"], "body": "none"}


def build():
    s = S("static", "static-ui-entry-pages", "Entry pages of the bundled UIs (admin, player, paella, editor, studio, login) and their redirects. "
          "Contract: the URL layout of the unchanged UIs (formats.md, static_aliases).", ["ui", "read-only"])
    for i, p in [("login", "/login.html"), ("admin-ui", "/admin-ui/index.html"), ("engage-ui", "/engage/ui/index.html"),
                 ("engage-watch", "/engage/ui/watch.html"), ("paella8", "/paella8/ui/index.html"), ("editor", "/editor-ui/index.html")]:
        s.get(i, p, accept="text/html", observe=obs(("Content-Type",)))
    for i, p in [("welcome-style", "/styles/login.css"), ("welcome-script", "/scripts/login.js"), ("welcome-img-missing", "/img/does-not-exist.png")]:
        s.get(i, p, accept="*/*", expect=[200, 404], observe={"headers": ["Content-Type"], "body": "none"})
    for i, p in [("r-admin-ui", "/admin-ui"), ("r-admin-ui-slash", "/admin-ui/"), ("r-studio", "/studio"), ("r-rest-docs", "/rest-docs/"),
                 ("r-docs", "/docs.html"), ("r-ltitools", "/ltitools/"), ("r-logout", "/j_spring_security_logout"), ("r-workflow-samples", "/workflow/samples")]:
        s.get(i, p, accept="text/html", expect=[301, 302, 303, 307, 200], observe=STATUS_ONLY)


    s = S("static", "static-docs-and-redirects", "REST docs pages every service gets, the player redirect, language list, health. "
          "Locations are compared, so the redirect targets are part of the contract.", ["docs", "read-only"])
    for i, p in [("services-docs", "/services/docs"), ("series-docs", "/series/docs"), ("adopter-docs", "/admin-ng/adopter/docs")]:
        s.get(i, p, accept="text/html", expect=[200, 302], observe=STATUS_ONLY)
    s.get("play-redirect", "/play/does-not-exist", accept="text/html", expect=[200, 301, 302, 307, 404], observe={"body": "none"})
    s.get("health", "/info/health", accept="*/*", observe=obs(("Content-Type",)))
    s.get("rest-docs-index", "/rest-docs/index.html", accept="text/html", expect="2xx", observe=obs())
    s.get("lti-root", "/lti", observe=obs())
    s.get("welcome-resources", "/welcome.html", accept="text/html", expect=[200, 302, 404], observe={"body": "none"})

