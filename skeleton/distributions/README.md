# Distributions

One subproject per node type (ADR-0002): `admin`, `adminpresentation`, `allinone`, `ingest`, `presentation`,
`worker`. A distribution contains no code; its pom lists the `-impl` artifacts of the services running on that node
type and the `-remote` artifacts of the ones it only calls, and `src/main/resources/application.properties` holds
the node type's configuration overrides. Pick one with a Maven profile (the root pom defines them):

```bash
./mvnw package                       # allinone (default profile)
./mvnw package -Padmin,worker        # selected distributions
./mvnw package -Pall-distributions   # all six
./mvnw package -Pworker -pl distributions/worker -am   # one distribution plus what it needs
```

The result is `distributions/<name>/target/quarkus-app/quarkus-run.jar`. For development use
`./mvnw quarkus:dev -Padmin -pl distributions/admin -am`.

## Running a node
`admin` and `worker` are runnable applications (the other four still only assemble modules). Start one from the build
output; a node needs a certificate (development ones are generated with `-Dopencast.dev-certs.dir`, the generator is in
the build unless `-Dno-dev` is given):

```bash
java -Dopencast.dev-certs.dir=/tmp/oc-certs -Dopencast.node.name=worker -jar distributions/worker/target/quarkus-app/quarkus-run.jar
```
Two nodes together: `scripts/run-two-nodes.sh`, see ../README.md ("Two nodes on one machine").

What a node type's `application.properties` holds (read the files, they are commented):
* **identity**: `opencast.node.name`, `opencast.node.url` (becomes the host in the service registry), directories
  (`opencast.storage.dir` shared between nodes, `opencast.node.dir` node-local);
* **HTTP / mTLS** (ADR-0006): one TLS port (`quarkus.http.ssl-port`), `client-auth=request`, TLS configuration `node`;
  `/internal/**` requires the role `node` (module `node-security`); certificates from `quarkus.tls.node.*` (PEM files)
  or `-Dopencast.dev-certs.dir`;
* **database**: H2 file with `AUTO_SERVER` (two processes can open it) by default; `-Dquarkus.profile=postgresql` or
  `mariadb` at *build* time selects the driver and the Flyway placeholders, URL and credentials are runtime settings
  (`quarkus.datasource.jdbc.url|username|password`); schema by Flyway (`quarkus.flyway.locations`);
* **per-service settings** under `opencast.<service>.*` (see each module's `@ConfigMapping`).

## How to add a module to a distribution
1. **pom.xml**: add `<dependency>` for the `-impl` artifact (or `-remote`, if the service runs on another node type)
   with `<version>${project.version}</version>`. Keep the three groups of the poms in their order: node basics, services
   that run here (`-impl`), services only called (`-remote`). Exactly one implementation per `-api` (build rule,
   ADR-0002). Exemptions for APIs without implementation yet (`apiOnly` of the enforcer rule in the pom) go away when
   the `-impl` arrives; the ffmpeg-based services are named `X-ffmpeg` and need an entry for the same reason.
2. **Schema**: if the module has Flyway scripts (`db/migration/<name>/V<n>.<m>__*.sql`), append its folder to
   `quarkus.flyway.locations` in `application.properties`. Version numbers are unique across modules.
3. **Configuration**: defaults belong in the module (`@ConfigMapping`, `META-INF/microprofile-config.properties`); add a
   line to `application.properties` only when this node type needs another value.
4. **Services on another node**: the worker needs the `-impl` (it registers itself at startup through
   `@RegisteredService`), the nodes that call it need the `-remote` plus `opencast-node-client` (already there).
5. Build and look: `./mvnw -B -Padmin,worker -pl distributions/admin,distributions/worker -am package -DskipTests`, then
   `scripts/run-two-nodes.sh` and `curl .../services/services.json`; the log lists "Registered service ..." per service.
6. A new node scenario for the integration test goes into `distributions/ittests` (profile `two-node`).
