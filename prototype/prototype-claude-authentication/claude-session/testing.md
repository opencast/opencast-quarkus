# Testing the application

All commands run from the project root `opencast-quarkus-security/`. Requirements: JDK 21+, Maven, podman with podman-compose
(or Docker with `docker compose` – replace `podman` with `docker` below).

## 1. Build and run the automated tests

```bash
# Everything: all modules + dist-allinone, with all tests (H2, no running databases needed)
mvn -P dist-allinone clean install

# Build without tests
mvn -P dist-allinone clean install -DskipTests
```

Single modules (after one `install`, because Quarkus tests resolve sibling modules from the local
Maven repository):

```bash
mvn -pl modules/tenant-impl test                     # tenant resolution, catalog, connections
mvn -pl modules/database test                        # entities vs. db/ scripts
mvn -P dist-allinone -pl assemblies/dist-allinone test   # end-to-end + core tests
```

Check the module rule (only -api dependencies) without building everything:

```bash
mvn validate        # runs the maven-enforcer-plugin rule in every module
```

A library module that depends on an `*-impl` module fails with "Modules may only depend on the
-api modules of other modules …".

## 2. Start the local databases in `docker-testing-setup`

```bash
podman compose up -d
podman compose ps          # all four should become "healthy"
```

Stop: `podman compose down`. Stop and delete all data (needed after changing scripts in `db/`):
`podman compose down -v`.

Container names: podman-compose uses `opencast-quarkus-security_tenant-a_1`, Docker Compose uses
`opencast-quarkus-security-tenant-a-1`.

### Look into the databases

```bash
podman exec -e PGPASSWORD=tenantMaster opencast-quarkus-security_tenant-master_1 \
  psql -h 127.0.0.1 -U tenantMaster -d tenantMaster -c "SELECT id, jdbc_url, enabled FROM tenant"

podman exec -e PGPASSWORD=tenantA opencast-quarkus-security_tenant-a_1 \
  psql -h 127.0.0.1 -U tenantA -d tenantA -c "SELECT username, email FROM users" -c "SELECT common_name FROM plant"
```

## 3. Run the application

```bash
mvn -P dist-allinone clean install -DskipTests
java -jar assemblies/dist-allinone/target/quarkus-app/quarkus-run.jar
```

It listens on `http://localhost:8080` and connects to tenantMaster on `localhost:5432`.

Dev mode (not verified yet whether changes in `core/` are reloaded):

```bash
mvn -P dist-allinone install -DskipTests
mvn -f assemblies/dist-allinone/pom.xml quarkus:dev
```

## 4. Try the endpoints

Test users (password for all: `password`): tenantA `alice.anderson`, `adam.adler`; tenantB
`bob.brown`, `bella.berg`; tenantC `carla.clark`, `chris.cole`. The first user of each tenant has
`ROLE_ADMIN`, the second `ROLE_USER`. After changing scripts in `db/`, recreate the databases with
`podman compose down -v` and `podman compose up -d`.

| Command | Expected |
|---|---|
| `curl -i localhost:8080/api/greeting` | 401 (no tenant) |
| `curl -i -H 'Organization-Id: tenantA' localhost:8080/api/greeting` | 200 `hello` |
| `curl -i -u alice.anderson:password -H 'Organization-Id: tenantA' localhost:8080/api/info/me` | 200 `alice.anderson` |
| `curl -i -u bob.brown:password -H 'Organization-Id: tenantB' localhost:8080/api/info/me` | 200 `bob.brown` |
| `curl -i -u carla.clark:password -H 'Organization-Id: tenantC' localhost:8080/api/info/me` | 200 `carla.clark` |
| `curl -i -u alice.anderson:password -H 'Organization-Id: tenantB' localhost:8080/api/info/me` | 401 (alice is not a tenantB user) |
| `curl -i -u alice.anderson:wrong -H 'Organization-Id: tenantA' localhost:8080/api/info/me` | 401 |
| `curl -i -H 'Organization-Id: tenantA' localhost:8080/api/info/me` | 401 with `www-authenticate: basic realm="Opencast"` |
| `curl -i -u alice.anderson:password localhost:8080/api/info/me` | 401 (no tenant) |
| `curl -i -u alice.anderson:password -H 'Organization-Id: tenantZ' localhost:8080/api/info/me` | 401 (unknown tenant) |
| `curl -i -H 'Organization-Id: bad id' localhost:8080/api/greeting` | 401 (invalid id) |
| `curl -i -H 'Organization-Id: __bootstrap' localhost:8080/api/greeting` | 401 (reserved id) |

## 5. Add and disable a tenant without restart

Adds `tenantA2`, pointing at the tenantA database. The application picks it up within the refresh
interval (10s).

```bash
podman exec -e PGPASSWORD=tenantMaster opencast-quarkus-security_tenant-master_1 \
  psql -h 127.0.0.1 -U tenantMaster -d tenantMaster -c \
  "INSERT INTO tenant (id, jdbc_url, username, password) VALUES ('tenantA2', 'jdbc:postgresql://localhost:5433/tenantA', 'tenantA', 'tenantA')"

# after ~10s: 200 alice.anderson
curl -i -u alice.anderson:password -H 'Organization-Id: tenantA2' localhost:8080/api/info/me

# disable; after ~10s the same request gives 401
podman exec -e PGPASSWORD=tenantMaster opencast-quarkus-security_tenant-master_1 \
  psql -h 127.0.0.1 -U tenantMaster -d tenantMaster -c "UPDATE tenant SET enabled = FALSE WHERE id = 'tenantA2'"

# clean up
podman exec -e PGPASSWORD=tenantMaster opencast-quarkus-security_tenant-master_1 \
  psql -h 127.0.0.1 -U tenantMaster -d tenantMaster -c "DELETE FROM tenant WHERE id = 'tenantA2'"
```

## What has been verified

- Sections 1 and 2: run during the session (all tests green; databases checked with psql).
- Sections 3–5 against PostgreSQL: **not** run yet. The tenant behaviour is covered by the H2-based
  tests in `modules/tenant-impl`.
