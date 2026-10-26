# Proposal: operator configuration layout (ADR-0004 open questions)

Status: **proposal** from P0-9, for a human decision. Nothing here is accepted. What is implemented is only the
mechanism; every choice below can be reversed by changing defaults, not code.

## Question 1: single file, one file per module, or `conf.d`?

**Proposal: a directory of small `*.properties` files (`conf.d` style), one file per service or topic.**

* The distribution sets `quarkus.config.locations` to that directory; the default is the container / package path
  (e.g. `/etc/opencast/conf.d`), overridable with the environment variable `QUARKUS_CONFIG_LOCATIONS`.
* Files are merged. Demonstrated by `OperatorConfigLayoutTest` in `modules/workflow-definition-impl`: two files in a
  directory, both seen by two different `@ConfigMapping` interfaces, jar defaults still apply for keys not mentioned.
  Verified: Quarkus 3.40.1 accepts a directory in `quarkus.config.locations`. **Not verified:** the order in which files
  of one directory override each other, so rule for operators: do not set the same key in two files.
* Environment variables keep working for everything (`OPENCAST_CONTENT_WATCH_ENABLED=true`), which is what containers
  and Kubernetes use.
* File naming: `<service>.properties`, e.g. `smtp.properties`, `workflow-definitions.properties`; keys keep the full
  `opencast.<service>.*` name, so a key found in a log or doc can be searched for verbatim.
* Why not one big file: matches today's one-file-per-service habit (`etc/org.opencastproject.*.cfg`), diffs and
  configuration management stay small, and the old-to-new config migration tool (Phase 4) can map one `.cfg` to one
  file. Why not one file per module jar: operators should not need to know which jar a service lives in.
* Properties format, not YAML: no extra dependency (`quarkus-config-yaml` would be new), same syntax as the old `.cfg`.
* Secrets: environment variables or Kubernetes secrets (`quarkus.config.locations` can also list a mounted secret
  directory). No decision on a vault; separate topic.

Alternatives considered: a single `application.properties` next to the app (simplest, but merges badly when several
packages or sysadmins own parts of it); one file per module jar (couples operators to the module structure).

## Question 2: shared storage or admin node for content in multi-node setups?

**Proposal: no cross-node content transport in the first release; every node reads its own content directory, as today
(each node has its own `etc/`).** Operators who need identical content on all nodes mount the same volume or
distribute it with their configuration management; the directory backend does not care.

* Keeps ADR-0007's "no new cross-node mechanism" and costs nothing now: workflow definitions are only needed on nodes
  that run the workflow service (admin / allinone), encoding profiles on workers.
* The seam for the alternative is `ContentSource`: a database- or HTTP-backed implementation that fetches from the
  admin node can be added later without touching consumers. Write that ADR when a deployment actually needs it.
* Open consequence to confirm with the multi-node work (ADR-0006): if workers must validate that a workflow's encoding
  profile exists, they read the same profile directory themselves; nothing is shipped over the wire.

## Mechanism that is implemented (for reference)

* `opencast.content.root` (default `etc`) + `opencast.content.sources.<type>.path` / `.extensions`; each consuming
  module ships its type's default in its own `META-INF/microprofile-config.properties`.
* Content is restart-loaded; `opencast.content.watch.enabled=true` turns on the `WatchService` watcher, which only
  triggers a rescan (the same code path as the startup load and as `ContentSources.refresh(type)`).

## Other open points found

* The shipped distribution still needs a place for `etc`-like content (workflows, profiles) in the package layout; the
  default `etc` is relative to the working directory only to keep tests simple. The distribution should set
  `opencast.content.root` to an absolute path.
* `javax.*` in test scope: see [test-scope-javax.md](test-scope-javax.md).
