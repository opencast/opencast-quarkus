# ADR-0004: Configuration and user-authored content

Status: **Proposed** (the separation is agreed; the file layout is still open)

## Context
Opencast keeps about 100 files in `etc/`, mixing two different things:

| Kind | Examples | Changes at runtime? |
|---|---|---|
| **Configuration** | `org.opencastproject.*.cfg` (per-service settings), `custom.properties`, SMTP, S3, OpenSearch, … | Restart is fine |
| **User-authored content** | `workflows/*.yaml` (20 shipped), `encoding/*.properties` (profiles), `acl/*.json`, `email/` templates, `listproviders/*.properties`, `lifecyclepolicies/*.yaml`, statistics providers, branding | **Yes**: people swap workflows and encoding profiles while the system runs |

Today both are loaded by Felix FileInstall (`ArtifactInstaller` implementations in 11 modules).

## Decision
1. **Configuration** moves to Quarkus config. Code reads configuration only through typed `@ConfigMapping` interfaces,
   one per service, under the namespace `opencast.<service>.*`. Because nothing reads files or properties directly,
   the physical layout (one file, one file per module, something in between) is a deployment choice that can change
   without code changes.
   - Defaults ship inside each module jar (`META-INF/microprofile-config.properties`).
   - A distribution may override defaults for its node type.
   - Operators override in files below a config directory (via `quarkus.config.locations`) and environment variables.
   - Configuration is restart-only. Opencast's `@Modified` live reconfiguration is not carried over; where a service
     really needs it, that is recorded in the ledger as a decision.
2. **User-authored content** is accessed only through a `ContentSource` abstraction (provided by a small shared
   module), never by reading files directly:
   - `list()`, `get(id)`, and change notifications (added / changed / removed) delivered as CDI events.
   - The first implementation reads a directory. The first version may load once at startup, but through the same
     interface and event flow, so hot reload is a matter of adding a `WatchService` watcher and not a redesign.
   - Consumers (workflow service, composer profiles, list providers, email templates, lifecycle policies, …) keep their
     existing parsing code and register for the events instead of implementing `ArtifactInstaller`.
   - Other backends (database, object storage) can be added later behind the same interface.
3. **Formats** of workflows and encoding profiles stay as they are for now. They may change later if a migration is
   provided (ADR-0010).

## Open
- Granularity of operator config files (single file vs per module vs `conf.d`). The mapping layer makes this reversible.
- Whether content in a multi-node setup is read from shared storage on every node or from the admin node.
  (Today each node has its own `etc/`.)
