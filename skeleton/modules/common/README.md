# common

Port of `opencast/modules/common` (task P0-7). One subproject, as decided on 2026-10-15; the package boundaries are
recorded and checked, see [PACKAGES.md](PACKAGES.md). Related subprojects: [common-jpa-impl](../common-jpa-impl),
[message-broker-api](../message-broker-api) (not in the reactor yet), [security-stub](../security-stub).

## Checks that run with `./mvnw -pl modules/common verify`
| Check | Where |
|---|---|
| Banned dependencies (ADR-0011) | Maven Enforcer, parent pom |
| Banned APIs in the compiled classes and sources (`org.osgi`, Java EE `javax`, Spring, EclipseLink, c3p0, commons-lang 2, ...) and no unrecorded library | `PackageDependencyTest` (uses the JDK's `jdeps`, no extra library) |
| Package dependencies are as recorded; [PACKAGES.md](PACKAGES.md) is current | `PackageDependencyTest`; after a deliberate change `-Dpackage-graph.update=true` rewrites `src/test/resources/package-dependencies.txt`, `external-packages.txt` and `PACKAGES.md` |
| The 58 ported unit test classes | surefire, JUnit 4 through the vintage engine |
| CDI wiring that replaced the DS components | `CdiWiringTest` (`@QuarkusTest`) |
| L1 golden tests: 7 suites, 165 cases, recorded from the reference's `opencast-common` jar | `GoldenReplayTest` |

### L1 golden tests
Suites: `mediapackage` (parsing, serialization to XML and JSON, builders, flavors), `acl` (parsing, merging, evaluation),
`xml-utils` (safe parsing of Dublin Core and other catalogs), `util` (URLs, dates, mime types, checksums, property
expansion, config helpers), `security-jaxb`, `job`, `zip`. The suites are in `src/test/java/org/opencastproject/golden`
and compile against both the reference and the ported classes. The inputs are in `src/test/resources/golden/l1/<suite>.cases.json`,
the recordings in `<suite>.json` (format: `harness/docs/l1-golden.md`, schema 1).

`golden/record.sh [suite ...]` re-records them from the reference jar (`reference/work/jacoco/classes`, taken from the
reference image) with the library versions of `opencast/pom.xml`. Re-run it only when the reference pin or a cases file
changes. `GoldenReplayTest` replays them on the ported classes and writes `target/golden/<suite>.json`, so
`oc-harness l1-compare` can produce the readable report. Known differences are listed with a reason in
`golden/l1/deviations.json`; a listed case that no longer differs fails the test.
Comparison rules in the test: JSON by value, XML with XMLUnit `similar`, generated UUIDs are numbered by first
appearance, exception classes are compared after `javax.` -> `jakarta.`.

## What changed (and what downstream ports must change)
OSGi / DS wiring (ADR-0003):

| Was | Is |
|---|---|
| `OsgiUtil.getContextProperty`, `getOptContextProperty`, `getComponentContextProperty`, `registerServlet` | removed; read the value through `@ConfigMapping` |
| `OsgiUtil.getCfg*`, `getOptCfg*`, `filterByPrefix` (Dictionary / Map) | kept (the class keeps its name for now); throw the unchecked `org.opencastproject.util.ConfigurationException` instead of the OSGi one |
| `RestUtil.getEndpointUrl(ComponentContext, ...)` | `getEndpointUrl(String serverUrl, String servicePath)` |
| `SecurityUtil.createSystemUser(ComponentContext, Organization)`, `getSystemUserName(ComponentContext)` | `createSystemUser(String, Organization)` (existing), `getSystemUserName(String configured)` |
| `AbstractJobProducer.activate(ComponentContext)` | `activate(Optional<Boolean> acceptJobLoadsExceedingMaxLoad)`, call it from the subclass' `@PostConstruct` |
| `RemoteBase` `@Reference` setters | `@Inject` setters |
| `XProperties.setBundleContext` / `getBundleContext` and the framework-property lookup | removed |
| `RestConstants.HTTP_CONTEXT_ID`, `SERVICES_FILTER`, `HTTP_ALIAS`, `HTTP_CLASSPATH`, `HTTP_SPA_REDIRECT`, `HTTP_WELCOME`, `SharedHttpContext` | removed (OSGi whiteboard / bundle headers); the other constants stay |
| `ChainingMediaPackageSerializer` (`@Component`, ranking 1000, dynamic references) | `@ApplicationScoped @Alternative @Priority(1000)`, so a plain `@Inject MediaPackageSerializer` gets the chain; it finds the other serializers through the `BeanManager`, because `@All` / `Instance` hide the non-alternative beans when an alternative exists (found by `CdiWiringTest`). Serializers are fixed at build time now. |
| `DBSessionFactoryImpl` (`@Component`, `@Modified`) | `@ApplicationScoped`, `@ConfigMapping(prefix = "opencast.db")`, key `transaction-retries-max` (default 5); was `transaction.retries.max` in `org.opencastproject.db.DBSessionFactoryImpl.cfg` |
| `ReadinessIndicator` | the OSGi capability is gone, the class remains as a marker |

Libraries and namespaces:
* `javax.xml.bind`, `javax.persistence`, `javax.servlet`, `javax.ws.rs` -> `jakarta.*`; `httpclient-osgi` / `httpcore-osgi` -> plain `httpclient` / `httpcore` (BOM).
* TrueZIP (`ZipUtil`, `IoSupport`) -> `java.util.zip` / `java.io` (ADR-0011, item 5).
* EclipseLink / c3p0 are gone: `DBUtils.isTransactionException` looks for the `SQLException` in the cause chain instead
  of EclipseLink's `DatabaseException`; `DBTestEnv` only uses standard `jakarta.persistence.*` properties and takes the first
  JPA provider on the test classpath (a module that uses it needs Hibernate and H2 in test scope, see `DBSessionTest`).
* Not carried over: `slf4j-reload4j` and `log4j.properties`, `ical4j` / `threeten-extra` / Saxon-HE as compile
  dependencies (unused in this module; `scheduler-api` has to declare `ical4j` itself, `ical4j.properties` and `tz.alias`
  stay in the resources), `jsr305` (see message-broker-api).
* Versions that the Quarkus BOM does not manage are pinned in this pom (jettison 1.5.7, freemarker 2.3.32, joda-time
  2.14.0, json-simple 1.1.1, and for tests JUnit 4.13.2, EasyMock 5.5.0, XMLUnit 1.6, xml-matchers, json-path / xml-path
  6.0.1, Saxon-HE 9.6.0-4), the values of `opencast/pom.xml`. They belong in the parent's `dependencyManagement`
  (see `tasks/proposals/common-port.md`).
* `StaticResource` is still a servlet (`jakarta.servlet-api` in `provided` scope). Static UIs move to
  `META-INF/resources` (SPEC question 7); whether the class is still needed is decided with the UI modules.

## Deviations from the reference behaviour
1. **`ZipUtil`** (JDK instead of TrueZIP): entry names are written as UTF-8 (TrueZIP: IBM437, other characters became `?`);
   reading honours the UTF-8 flag and otherwise uses IBM437 like before; extraction refuses entries outside the target
   directory (new); `.jar` / `.war` / `.ear` are accepted for `unzip` as before. Messages of the exceptions TrueZIP replaced
   when unmounting a non-archive are not reproduced (class `IllegalArgumentException` is).
2. **`OsgiUtil.getCfg*` exceptions**: unchecked `org.opencastproject.util.ConfigurationException`, message
   `Configuration property <key> does not exist | is blank | not an integer`. (Listed in `deviations.json`.)
3. **`DBUtils.isTransactionException`** looks at the whole cause chain, not only at EclipseLink's `DatabaseException`.
4. **`IoSupport.writeUTF8File`** writes UTF-8 explicitly (it used the platform charset, which is UTF-8 on Java 18+ anyway).
5. **Job mapping** in `common-jpa-impl`, see there.
6. **`XProperties`** no longer consults OSGi framework properties when expanding `${...}`.

## Operator-visible changes (for the migration notes)
* `org.opencastproject.db.DBSessionFactoryImpl.cfg`, `transaction.retries.max` -> `opencast.db.transaction-retries-max`.
* `org.opencastproject.job.load.acceptexceeding` (framework property, read by `AbstractJobProducer`) must be mapped by
  each job producing service's own config mapping.
* Security stub: `opencast.security.stub.admin-user` (default `admin`) replaces `org.opencastproject.security.admin.user`.
