# node-security (ADR-0006)

Node identity for the single-port mTLS model, plus development certificates.

* `NodeRoleAugmentor` grants role `node` to an identity established by a client certificate if `NodeDirectory` accepts
  its CN / DNS SANs. Default bean: `AnyTrustedCertificateNodeDirectory` (everything the TLS trust store accepted). The
  registry check of ADR-0006 decision 3 is a bean implementing `NodeDirectory` (it overrides the `@DefaultBean`).
* `META-INF/microprofile-config.properties`: policy `node-only` (`roles-allowed=node`) and the permission
  `quarkus.http.auth.permission.internal` for `/internal` and `/internal/*`. A distribution still sets
  `quarkus.http.ssl.client-auth=request` and its TLS configuration (`quarkus.tls.node.*`,
  `quarkus.http.tls-configuration-name=node`) because those are deployment choices. Without client auth every
  `/internal/**` request is 401, which is the safe failure.
* `dev.DevCertificates` / `dev.DevCertificateConfigSource` (BouncyCastle, **optional** dependency: add
  `org.bouncycastle:bcpkix-jdk18on` in test/dev scope where `-Dopencast.dev-certs.dir=<dir> -Dopencast.node.name=<name>`
  is used). Production never loads these classes. Different `opencast.dev-certs.ca` names (property or
  `DevCertificates.ensure(dir, ca, node)`) give independent CAs for negative tests.

Rules for other `/internal`-less endpoints classified internal (the prefix rules in `mtls-spike/application.properties`)
are not part of this module; they go away if every internal endpoint gets an `/internal` path.

A `@QuarkusTest` in a subproject that depends on sibling subprojects needs the `quarkus-maven-plugin`
(`generate-code`, `generate-code-tests`) in its pom, otherwise the Quarkus test bootstrap cannot resolve the
reactor siblings (see `node-client/pom.xml`).
