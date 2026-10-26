# serviceregistry-impl

The service registry of a cluster: hosts, service registrations, the job queue in the database, the job dispatcher, the
incident service and their REST endpoints. Ported in P0-8 (entities, schema) and L3-A (everything else). Design:
ADR-0005 (persistence), ADR-0006 (multi-node).

## Parts
| class | job |
|---|---|
| `ServiceRegistryJpaImpl` | the `ServiceRegistry` of `common`: host and service registration, jobs, load, statistics, error states, heartbeat. Registers this node at startup, unregisters it at shutdown. |
| `JobDispatcher` | dispatches QUEUED/RESTART jobs to the least loaded service by `POST <host>/internal<path>/dispatch`. Runs on every node; `DispatchLeaseManager` (lease row `oc_dispatch_lock`) lets one node at a time dispatch. |
| `DispatchHttpClient`, `JdkDispatchHttpClient` | the little the registry needs from an HTTP client (dispatch POST, heartbeat HEAD). Default: JDK client with the TLS registry configuration `node` (client certificate). Replace by providing another CDI bean of the interface. |
| `ServiceRegistrar` | registration by annotation: registers every CDI bean whose class has `@RegisteredService` (module `serviceregistry-api-ext`), replaces `RestServiceTracker`. |
| `IncidentServiceImpl` | incident service; scans the class path for `incident-l10n/*.properties` at startup instead of listening to OSGi bundles. |
| `NopServiceImpl` | no-op job producer for tests of the dispatch chain. |
| `endpoint/ServiceRegistryEndpoint` | the 8 external endpoints below `/services`. |
| `endpoint/ServiceRegistryInternalEndpoint` | the node-to-node endpoints below `/internal/services`. |
| `endpoint/IncidentServiceEndpoint` | `/incidents` (not renamed: the inventory has no `internal_path` for it). |
| `endpoint/NopServiceEndpoint` | `/internal/nop`, registered as `/nop`. |
| `jpa/*`, `ServiceRegistryRepository`, `db/migration/serviceregistry/V10.1` | entities, Flyway schema, the P0-8 data access slice. |

## Registering a service (all service modules)
```java
@Path("/internal/composer")                                  // node-to-node endpoints live below /internal
@RegisteredService(type = "org.opencastproject.composer", path = "/composer", jobProducer = true)
public class ComposerServiceEndpoint extends AbstractJobProducerEndpoint { ... }
```
`path` is what the registry stores and what remote proxies use (`RemoteBase` adds `/internal`); if it is left out it is
the class's `@Path` without a leading `/internal`. A job producer must serve `POST` and `HEAD` on `.../dispatch`
(inherit from `AbstractJobProducerEndpoint`). `publish = false` keeps a resource out of the registry.

## Configuration (`opencast.service-registry.*`, see `ServiceRegistryConfig`)
Old key -> new key. All are read at startup only (no `ManagedService`/`@Modified`).

| old (file) | new |
|---|---|
| `org.opencastproject.server.url` (config.properties) | `host-url` (default `${opencast.node.url}`, else `http://localhost:8080`) |
| `org.opencastproject.server.nodename` | `node-name` (default `${opencast.node.name}`) |
| `org.opencastproject.jobs.url` | `jobs-url` |
| `org.opencastproject.server.maxload` | `max-load` (default: number of cores) |
| `org.opencastproject.job.load.acceptexceeding` | `accept-job-loads-exceeding` |
| `org.opencastproject.encoding.workers`, `.threshold` | `encoding.workers`, `encoding.threshold` |
| `org.opencastproject.statistics.services.max_job_age` | `statistics.max-job-age-days` |
| `...serviceregistry.impl.ServiceRegistryJpaImpl.cfg`: `max.attempts`, `no.error.state.service.types`, `jobstats.collect` | `max-attempts-before-error-state`, `no-error-state-service-types`, `statistics.collect-job-statistics` |
| `...serviceregistry.impl.JobDispatcher.cfg`: `dispatch.interval` (seconds), `dispatch.lock.timeout` (seconds) | `dispatch.interval` (duration, `0` = this node never dispatches), `dispatch.lock-timeout` |
| (fixed 60 s) | `heartbeat-interval` |

## Differences from the OSGi module
* Wiring: CDI; the cycle registry -> incident service -> registry/workflow service is broken with lazy `Instance<>`
  (`incidentService` in the registry, `workflowService` in the incident service). Without a workflow service on the node
  the incident tree falls back to the child jobs.
* The registry class is `@ApplicationScoped`; start and stop run as `StartupEvent`/`ShutdownEvent` observers (before the
  datasource is closed). Order at shutdown: dispatcher (priority 1000), services (2000), host (3000).
* `Job.url` points to `/internal/services/job/<id>.xml` (the resource moved, ADR-0006).
* The job version starts at 1 (as with EclipseLink; Hibernate starts at 0) and a stale update is refused by an explicit
  check in `updateInternal` (Hibernate does not compare a version set by the application).
* Job arguments are copied into a modifiable list (Hibernate merges into the persistent collection).
* Organisation: not stored (ADR-0005); `Job.getOrganization()` is filled from the security service.
* Karaf shell command `MaintenanceCommand` (empty shell) is dropped; maintenance mode is set through
  `POST /services/maintenance`.
* `ServiceUnavailableException`/`UndispatchableJobException` of this package are gone, the ones of `common` are used.

## Tests
`./mvnw -B -pl modules/serviceregistry-impl -am verify` (needs Docker for PostgreSQL/MariaDB; the `*PostgresTest` and
`*MariaDbTest` classes repeat the registry, job, dispatch and persistence tests on those databases).
Tests share the database of the running application; `RegistryFixture.clean` empties the registry tables.
