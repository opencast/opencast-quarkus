# Configuration and content conventions (ADR-0004)

Code reads **configuration** only through `@ConfigMapping` interfaces and **user-authored content** only through
`ContentSource`. Never `System.getProperty`, `ConfigProvider.getConfig()`, `@ConfigProperty` scattered through a class,
or `new File(".../etc/...")`. The reference implementation of everything below is the `content-*` and
`workflow-definition-*` subprojects.

## Configuration: one mapping per service
* One `@ConfigMapping` interface per service, in the `-impl` subproject, prefix `opencast.<service>` with the service
  name in kebab-case (`opencast.workflow-definitions`, `opencast.content`). Nested interfaces for groups; `Map<String,
  Group>` for open-ended sets; `Optional<T>` for keys without default.
* Defaults live in the mapping (`@WithDefault`) or, for values several modules share or a distribution wants to
  override, in the jar's `META-INF/microprofile-config.properties`. A mapping with unsatisfied required keys fails at
  startup: prefer a default that is safe over a required key, unless there is no safe default.
* Use real types: `Duration`, `Path`, `boolean`, enums, `List<String>`; no parsing in the service.
* Comment the interface method with what the key does and the unit of anything numeric; the Javadoc is the reference.
* Injection: `@Inject WorkflowDefinitionConfig config;` (or constructor). Config is read-only and restart-only; no
  `@Modified`. Do not cache values read from a mapping, there is no reason to.
* Key naming: `opencast.<service>.<kebab-case-key>`. The old key and its `etc/*.cfg` file go into the ledger notes so the
  Phase 4 config migration can map them.
* Where the files come from for operators (directory of property files, environment variables) is a deployment choice:
  see tasks/proposals/config-layout.md. Tests override with `QuarkusTestProfile#getConfigOverrides`.

Example: `WorkflowDefinitionConfig` (`opencast.workflow-definitions.require-operations`).

## Content: ContentSource
* A content type is a name (`workflows`) plus a configuration entry
  `opencast.content.sources.<type>.path` (relative to `opencast.content.root`, or absolute) and optional
  `.extensions`. The consuming module ships the default in its own `META-INF/microprofile-config.properties`.
* A consumer injects `ContentSources` (the api interface; the backend is chosen by the distribution) and observes
  `ContentChange` events:

      void onChange(@Observes ContentChange change) {
        if (!"mytype".equals(change.type())) return;
        switch (change.kind()) { ... contentSources.require("mytype").get(change.id()) ... }
      }

  The first load at startup fires `ADDED` for every entry through the same events, so there is a single code path.
  Observers run synchronously; an exception in one observer is logged and does not stop the others.
* Keep the existing parsing code, parse in the observer, keep your own index. Remember which entry id produced which
  object (`REMOVED` only carries the entry id).
* Hot reload is `opencast.content.watch.enabled=true` (off by default). Tests do not need it: call
  `ContentSources.refresh(type)` after changing files.
* Entry ids are relative paths with `/`; do not give them meaning beyond identity.

Example: `WorkflowDefinitionServiceImpl`.

## Operator-visible changes (for the migration notes)
| Old | New |
|---|---|
| `etc/workflows/*.yaml` (+ `.xml`) watched by Felix FileInstall | `<opencast.content.root>/workflows/*.yaml\|yml`, loaded at startup; hot reload via `opencast.content.watch.enabled`. Format unchanged. **XML workflow files are not loaded** (see deviations in the P0-9 report). |
| Workflow files with a `.yaml` extension are removed or edited at runtime | seen after restart by default; immediately with the watcher on |
| Invalid workflow file: warning in the log | same, and listed by `WorkflowDefinitionService#failures()` |
