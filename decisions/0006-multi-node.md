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
external callers: move node-to-node calls to a dedicated `/internal` prefix. Proven by the P0-10 spike (see the update below).

## Update 2026-10-15 (P0-10 spike): chosen option and evidence  <!-- P0-10 -->
**Chosen: one port, `quarkus.http.ssl.client-auth=request`, per-path permissions, and node-to-node traffic on a
dedicated `/internal/<original path>` prefix.** The spike is `skeleton/modules/mtls-spike` (see its README).

- The P0-2 inventory shows the same paths serving both kinds of caller (e.g. `/recordings`, `/workflow`, `/series`,
  `/files`), and a path pattern cannot tell the callers apart. The human decision of the same day therefore moves
  node-to-node calls to `/internal/...`; `endpoints.yaml` records it as `internal_path`. All of `/internal/**`
  requires a valid client certificate (`quarkus.http.auth.permission.internal.*`, policy `roles-allowed=node`);
  external endpoints are never below `/internal`.
- Human decisions of 2026-10-15 recorded here: paths used by both clients and nodes get `/internal/<path>` for
  node-to-node calls, external paths stay unchanged; the user directory (`/users`, `/roles`, `/groups`, `/user-utils`)
  is internal; working-file-repository `/files/**` is split (GET/HEAD external, writes/deletes/collection management
  internal). The spike test follows whatever `endpoints.yaml` says. At the time of the spike the file was not yet
  regenerated for the `/files` split; if a newly internal endpoint has no `internal_path`, the test fails naming it
  until it gets an alias or a rule.
- Endpoints classified `internal` that nodes do not call have no alias (76 of 250 at the time of the spike) and stay on
  their own paths, protected by prefix rules with carve-outs for the few external endpoints below them. That works,
  but is the fragile part (see "Findings"); a proposal suggests giving them `/internal` paths too.
- Node identity: with `client-auth=request` an anonymous caller gets HTTP 401 on a restricted path, an untrusted
  certificate is never sent by the client / rejected, a trusted one yields an identity (principal = subject DN) to
  which `NodeRoleAugmentor` adds role `node`. The registry lookup of ADR-0006 decision 3 belongs there.
- Dev and test certificates: `DevCertificates` (BouncyCastle, PEM, EC P-256, a real CA with `CA:TRUE` and node
  certificates with server and client usage, SAN `localhost`/`127.0.0.1`/node name). A `ConfigSourceProvider` exposes
  them as TLS registry configuration `node` when `-Dopencast.dev-certs.dir=<dir> -Dopencast.node.name=<name>` is set,
  so dev mode, `@QuarkusTest` and spawned node processes use one mechanism.

Evidence (`./mvnw -pl modules/mtls-spike verify`, Quarkus 3.40.1, JDK 21):
1. `InternalEndpointsMtlsTest` (`@QuarkusTest`, 977 dynamic tests) reads `contract/endpoints.yaml` and serves a stub
   route for every served path. For every restricted path: no certificate -> 401, certificate of another CA -> 401 or
   handshake failure, node certificate -> 200. For every `internal` endpoint it also asserts it is never served open
   and that a moved endpoint is gone from its old path. External and `unknown` endpoints must stay open without a
   certificate. Mutation check: emptying one prefix rule makes 92 tests fail with the offending path in the message.
2. `NodeToNodeIT` starts two packaged instances on different ports with different node certificates: B calls an
   internal endpoint of A with its certificate (A sees `CN=node-b`), and vice versa; the same call without
   certificate gets 401; an external endpoint works without certificate; a certificate from another CA gets nowhere.

Findings:
- Quarkus picks the **most specific** matching path, but a rule that lists `methods` does not fall back to the broader
  prefix rule for the other methods: the unlisted methods ended with 403 for a valid node. A method-restricted rule
  must be paired with a rule for the remaining methods.
- A path pattern cannot express "all segments except these" (JAX-RS `{aclId}` next to `acls.json`); the split needs a
  method or an exact path. This is why shared prefixes are costly and `/internal` is the robust answer.
- `quarkus.http.ssl.client-auth=request` together with the programmatic `HttpSecurity.mTLS(...)` fails at startup
  ("already enabled"); roles from the built-in mechanism come from a CN/SAN mapping file, so a `SecurityIdentityAugmentor`
  is the simplest place for the node role. The built-in identity provider wins over a custom
  `IdentityProvider<CertificateAuthenticationRequest>`.
- The JDK rejects a trust anchor that is not a CA certificate; the `smallrye-certificate-generator` library issues
  non-CA "CA" certificates, so it cannot be used for a CA/leaf setup (BouncyCastle is used directly instead).
- The management interface stays unusable for this (see above); nothing in the spike contradicts that.
- Not covered: how real JAX-RS resources are protected (the test uses Vert.x stub routes; the permission mechanism is the
  same HTTP layer, but annotation-driven registration of `/internal` paths is still to be built), certificate rotation
  and reloading (`quarkus.tls.<name>.reload-period` not tried), HTTP/2, and the Apache HttpClient 4.5 client of decision 4
  (the spike client is the JDK `HttpClient` with the SSLContext of the TLS registry).

## Open
- Certificate provisioning and rotation (operator concern, but the docs and dev setup need a story; Dev Services
  need generated dev certificates).
- Whether job state transitions need more than the existing DB locking when running on Hibernate.
- Shared storage assumptions between nodes (workspace, working file repository, asset store) are unchanged for the
  prototype; the filesystem layout itself may change (ADR-0010).
