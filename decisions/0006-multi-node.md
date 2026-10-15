# ADR-0006: Multi-node coordination and mTLS

Status: **Accepted** (mTLS, keep the model); details **proposed**

## What exists today (read from the code)
- `serviceregistry` keeps hosts, service registrations and **jobs in the database**.
- `RestServiceTracker` (OSGi `ServiceTracker`) registers every published JAX-RS resource with its `service.type`,
  `service.path` and a job-producer flag.
- `JobDispatcher` dispatches QUEUED jobs to the least-loaded matching service via HTTP POST. Dispatching is decided by
  a lease (`DispatchLeaseManager`), so one node acts as dispatcher at a time. Nodes send heartbeats; hosts can be put
  into maintenance mode.
- Remote proxies (`*-remote`, 28 modules) extend `RemoteBase` and call the target service via `TrustedHttpClient`
  (digest authentication between nodes).

## Decision
1. **Keep the model and the logic:** database-backed registry and job queue, lease-based dispatcher election,
   heartbeat, maintenance mode, remote proxies picking a target through the registry. Reuse the code; replace only the
   OSGi mechanics and the node authentication.
2. **Registration by annotation.** An annotation on the REST resource class (type, path, job-producer flag) replaces
   the OSGi service properties. A startup component discovers annotated resources and registers them, replacing
   `RestServiceTracker`.
3. **Node-to-node authentication is mTLS** (Quarkus TLS registry, client certificates). It replaces `TrustedHttpClient`'s
   digest scheme. The node identity comes from the certificate (host name / SAN), which must match the registry host.
4. The HTTP client library may stay (Apache HttpClient 4.5, configured with the registry's SSL context) for the first
   version; replacing it is a separate, later decision.
5. Node roles stay as today (admin, presentation, worker, ingest, …), expressed as distributions (ADR-0002).

## Decided 2026-10-15: mTLS on the shared port
Internal endpoints (job and service endpoints) are on the same HTTP server as the external ones. We use a single port
with `quarkus.http.ssl.client-auth=request` and per-path permissions (`quarkus.http.auth.permission.*`) that require
an authenticated client certificate on internal paths; roles can be mapped from the certificate. The management
interface (a second HTTP server with its own port and TLS settings) is not practical: per the docs its endpoints can
only be declared by extensions, so our JAX-RS resources cannot be placed on it. An application can register low-level
Vert.x routes there, but that would mean rewriting every internal endpoint as a Vert.x route. Fallback if the P0-2 inventory shows the same paths serving both internal and
external callers: move node-to-node calls to a dedicated `/internal` prefix. Proven by the P0-10 spike.

## Open
- Certificate provisioning and rotation (operator concern, but the docs and dev setup need a story; Dev Services
  need generated dev certificates).
- Whether job state transitions need more than the existing DB locking when running on Hibernate.
- Shared storage assumptions between nodes (workspace, working file repository, asset store) are unchanged for the
  prototype; the filesystem layout itself may change (ADR-0010).
