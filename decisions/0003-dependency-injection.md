# ADR-0003: OSGi DS → CDI conversion rules

Status: **Accepted 2026-10-21**

Human note: this is mostly a record of conventions, not an architectural decision. Use the CDI features needed to model what
Opencast does; if one does not map, ask whether Opencast still needs that feature before asking how to replicate it.

## Decision
Conversion rules every module follows (details and examples go into the playbooks in Phase 2):

| OSGi | Quarkus |
|---|---|
| `@Component` | `@ApplicationScoped` (default); `@Singleton` only where needed |
| `@Reference` (single, static) | constructor or field `@Inject` of the API interface |
| `@Reference` multiple / dynamic (`add*/remove*` bind methods) | `@Inject @All List<T>` or `Instance<T>`; the `add/remove` registration methods disappear |
| `@Activate` / `@Deactivate` / `@Modified` | `@PostConstruct` / `@PreDestroy`; `@Observes StartupEvent` for eager start; no `@Modified` (see ADR-0004) |
| `BundleContext`, `ServiceTracker`, `ComponentContext` | removed; each use is analysed individually and recorded in the ledger notes |
| Service properties (`service.type`, `service.path`, …) | annotations (ADR-0006) or typed config |
| `@Designate` / ConfigAdmin `ManagedService` | `@ConfigMapping` (ADR-0004) |
| JAX-RS whiteboard registration | plain JAX-RS (`@Path`) resources as CDI beans in Quarkus REST |
| Servlets / filters | `quarkus-undertow` initially where the code is servlet-shaped, JAX-RS / Vert.x routes otherwise |

## Notes
- About 289 files use `BundleContext` / `ServiceTracker` / `ComponentContext` directly: these are the real porting work,
  not the annotation swap.
- Anything relying on services appearing / disappearing at runtime needs a human look: CDI beans are fixed at build
  time. Candidates are `RestServiceTracker` and the workflow-operation handler lookup.
- OSGi imports are on the banned list for finished modules.
