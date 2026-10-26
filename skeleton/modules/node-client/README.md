# node-client (ADR-0006)

`NodeHttpClient` is the CDI implementation of `TrustedHttpClient` (opencast-common) for node-to-node calls:
Apache HttpClient 4.5, one pooled client, SSLContext of the Quarkus TLS registry configuration named by
`opencast.node.client.tls-configuration` (default `node`). The certificate replaces the digest credentials; the old
`org.opencastproject.security.digest.*` keys are gone.

`RemoteBase` stays in `opencast-common` (`org.opencastproject.serviceregistry.api`). A `*-remote` proxy extends it as
before. New: node-to-node requests go to `/internal` + the registered service path (`RemoteBase#getRemotePath`,
`INTERNAL_PATH_PREFIX`); every endpoint that nodes call has that alias in `contract/endpoints.yaml`.

## Porting a `*-remote` module
Change `@Reference` → `@Inject`/CDI (already done in `RemoteBase`), drop the OSGi `@Component` properties, keep the code.
Add `opencast-node-client` to the distribution that contains the remote proxies (not as a dependency of the `-remote`
subproject; the proxies only need `opencast-common`).

## Behaviour
* Headers: `X-Opencast-Matterhorn-Organization` on every request (if a `SecurityService` bean exists); for registered
  node hosts (`NodeHosts`, from the service registry, 60 s cache) also the current job id and the user name.
* `RequestCustomizer` beans can change every request (the old URL signing of GET/HEAD is not done here).
* Failures: `TrustedHttpClientException` wraps the original exception, so `RemoteBase` still sees `ConnectException`,
  `SocketTimeoutException`, ... Non-2xx responses are returned, as before.
