# mTLS spike (P0-10, ADR-0006)

Not a product module and not part of any distribution. Shows that node-to-node calls work with client certificates on
the single HTTP port, and guards the rule "internal endpoints are not reachable without a client certificate".

* `application.properties`: `client-auth=request`, the `/internal/**` rule, and the rules for internal endpoints that
  stay on their own path.
* `DevCertificates` + `DevCertificateConfigSource`: development CA and node certificates, activated by
  `-Dopencast.dev-certs.dir=<dir> -Dopencast.node.name=<name>` (dev mode, tests, node processes). Production
  certificates are the operator's (set `quarkus.tls.node.*`).
* `NodeRoleAugmentor`: role `node` for every identity established by a client certificate.
* `SpikeResource`: `/spike/internal/whoami`, `/spike/external/hello`, `/spike/external/call-peer` (the "remote proxy").
* Tests: `InternalEndpointsMtlsTest` reads `contract/endpoints.yaml` (stub routes per path, so it follows the inventory);
  `NodeToNodeIT` starts two packaged instances. `./mvnw -pl modules/mtls-spike verify` runs both.

When `endpoints.yaml` changes and `InternalEndpointsMtlsTest` fails, the message names the path that is reachable
without a certificate: add or adjust a rule in `application.properties` (or, better, give the endpoint an `/internal` path).
