# Playbooks

One conversion recipe per module kind, written in Phase 2 from what the vertical slice taught us. Each playbook has:
the steps, before / after examples from real ported modules, the checks that must pass, and the typical traps.

Planned playbooks:
- `api-module.md` (`copy`: jakarta rename, banned-API check)
- `impl-with-jpa.md` (DS → CDI, EclipseLink → Hibernate, named queries, config mapping)
- `rest-endpoint.md` (JAX-RS resource, registration annotation for the service registry, external-contract tests)
- `remote-proxy.md` (`RemoteBase` subclasses, registry lookup, mTLS client)
- `workflow-operation.md` (31 modules; handler registration, config, content)
- `scheduled-job.md` (Quartz 1.x → 2.x, `quarkus-quartz`)
- `config-bound-service.md` (`@Designate` / ManagedService → `@ConfigMapping`)
- `content-consumer.md` (`ArtifactInstaller` → `ContentSource` events)
- `event-handler.md` (in-JVM update handlers, ADR-0007)

Mechanical steps should be scripts or OpenRewrite recipes kept next to the playbook.
