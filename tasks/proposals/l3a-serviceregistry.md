# Proposal: open points of the service registry port (L3-A)

Status: **proposal**, decisions needed from a human. The port implements the recommendation of each point and works
without a decision; reversing one is a small change as noted.

## 1. XML and JSON providers for the JAXB classes (`rest-support`, new subproject)
**Problem.** The REST endpoints return the JAXB classes of `common` (`JaxbServiceRegistrationList`, `JaxbJob`, ...). The old
stack (CXF, `RestPublisher` of the kernel) wrote XML with one JAXB context per class and JSON with its Jettison based
provider, i.e. `{"services":{"service":[{"type":...}]}}` (see `harness/golden/l2/info-service-registry.json`).
`quarkus-rest-jaxb` builds one JAXB context from all JAXB classes of the application and fails with the API modules
("Two classes have the same XML type name", interface typed fields in classes that are only parts of others);
`quarkus-rest-jackson` ignores the JAXB element names and wraps nothing (`{"registrations":[...]}`).

**Options.** (a) Own providers (done): XML with one context per `@XmlRootElement` class, JSON with Jackson using the
JAXB annotations and the root element as wrapper, plus the two exception mappers of the old `RestPublisher`
(`NotFoundException` -> 404, `UnauthorizedException` -> 401). (b) Make the JAXB classes work in a shared context
(rename XML types, remove interface fields): touches the wire types of many modules. (c) Change the JSON format
(Jackson defaults): breaks external clients.

**Recommendation.** (a), as a shared subproject `rest-support` that every endpoint module depends on. It matches the
reference format for the registry; fidelity is **not** verified against the golden files (see the report: the JSON of
`JaxbServiceRegistration` has `active`, `online`, `maintenance` and the trigger fields, the golden has not).
**Impact.** New subproject `rest-support` (needs `quarkus-jaxb`); every endpoint module gets the providers automatically.

## 2. Job version and optimistic locking (persistence mapping)
`JpaJob.version` starts at 1 (EclipseLink; Hibernate would start at 0) because the version is part of the job XML that
clients see and `JobTest.testVersionIncrements` expects it. A stale `updateJob` is refused by a version comparison in
`ServiceRegistryJpaImpl.updateInternal`: EclipseLink compared the version that `update()` copied from the client's job
into the managed entity, Hibernate takes the version it loaded and ignores the copy. This keeps the behaviour (two
registries updating the same job: the second one fails, the dispatcher relies on it). Alternative: `LockModeType.OPTIMISTIC`
on `em.find` with the version taken from the client, not needed. Needs the sign-off SPEC section 9 asks for (persistence
mapping).

## 3. Node-to-node paths of the registry's own endpoints
* The class `ServiceRegistryEndpoint` is split in two: the 8 external endpoints stay on `/services`, the other 27 are served
  only below `/internal/services` (the inventory's `internal_path`; the ledger's "33 internal" are these 27 plus the 5
  incident endpoints and the nop endpoint). `EndpointContractTest` compares the served paths with
  `contract/endpoints.yaml`, `ServiceRegistryEndpointTest` checks that the moved ones are gone from `/services`.
* The no-op job producer is served at `/internal/nop` although the inventory keeps `/nop/nop` (it has no alias since
  `node_to_node: no`): the dispatcher calls `<path>/dispatch` of every job producer below `/internal`, so `/nop/dispatch`
  would not be reachable by it. `/incidents` stays where the inventory has it.
* `Job.url` (in the job XML) now points to `/internal/services/job/<id>.xml`.

## 4. Dispatch design (stays with humans, ADR-0006 implemented unchanged)
Implemented as accepted: jobs and hosts in the database, a lease row elects one dispatching node, which POSTs to the
chosen service (`/internal/<path>/dispatch`) and moves the job to DISPATCHING; heartbeat by HEAD on the same path; two
missed heartbeats put a service offline. Real alternatives, for the record:
* **Pull instead of push.** Workers claim jobs of their types from the queue (`SELECT ... FOR UPDATE SKIP LOCKED` or
  an optimistic claim by version) and run them; no leader, no lease, no dispatch endpoint, no heartbeat HTTP traffic
  (liveness from a timestamp the node writes). Load balancing becomes "who asks", the max-load logic moves into the
  workers. Removes the dispatch endpoints of all 28 job producers and the node-to-node client from the dispatch path;
  costs polling latency (or LISTEN/NOTIFY on PostgreSQL only) and changes the semantics of "fairness" tests.
* **Lease through the cluster platform** (Kubernetes lease, Infinispan, ...) instead of the table: not available on
  a plain multi-VM install, which Opencast supports.
* Today's dispatcher loads jobs in pages of 100 and treats each job in its own transactions; a node that loses the lease
  in the middle of a round can still finish that round (the lease is renewed per round, not per job). Unchanged.

## 5. Incident texts: class path scan at startup
`incident-l10n/*.properties` (one per module and language) were stored when OSGi bundles were installed. Now
`IncidentServiceImpl` lists the `incident-l10n` directories of the class path at startup (directories and jars).
It does not see resources in a jar without directory entries or in a custom class loader. Alternative: a build step
that collects the files (Jandex-like index), or the modules listing their texts explicitly. Recommended only if the scan
turns out to fail in the packaged application (not checked: no distribution yet).

## Decisions (2026-11-03)
* §2 accepted as implemented; a concurrency test for two updaters of the same job is to be added.
* §4 accepted: keep push dispatch with the lease (ADR-0006 unchanged). Pull stays a possible later refactor.
* §1: checked against `harness/golden/l2/info-service-registry` on the running admin node (`OC_CA_FILE=<ca.crt> oc-harness
  replay --no-auth`). JSON wrapper, field names and types, XML namespace and element order, and the health and
  missing-type responses match. Differences: `Content-Type` carries `;charset=UTF-8` (golden: none), and the service
  list and counts differ because other services are not ported yet. Sign-off pending.
* §3 accepted. §5 accepted; verify the scan in the packaged application.
