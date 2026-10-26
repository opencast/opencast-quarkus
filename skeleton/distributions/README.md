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
