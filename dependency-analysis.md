# Opencast → Quarkus: dependency analysis

Date of analysis: 2026-10-15. Opencast version analysed: 22-SNAPSHOT (`opencast/`).

Method: read all 239 `pom.xml` files, `assemblies/karaf-features/src/main/feature/feature.xml`, and grepped
`opencast/modules` for API usage. Counts are numbers of Java files unless stated otherwise. Latest versions come
from Maven Central metadata. Quarkus facts come from quarkus.io, the Quarkus wiki and the Quarkiverse docs.
Nothing was built or run.

**Not verified:** the versions managed by the Quarkus BOM (Hibernate, Jackson, Quartz, HttpClient, ...), API
compatibility of the extensions listed (existence and release dates only), and the final contents of Quarkus 4.0
(Beta1 only).

---

## Part 1: Overview and recommendations

### 1.1 The big picture

Opencast is an **OSGi/Karaf application** (Karaf 4.4.12, Felix, Pax Web/Jetty, Aries JAX-RS whiteboard, CXF 3.6),
232 modules. Most of the porting effort comes from that runtime and from the `javax.*` namespaces, not from the
third-party libraries.

| Aspect | Opencast today | Count |
|---|---|---|
| OSGi DS components (`@Component`) | DI/wiring layer | 423 files |
| `BundleContext` / `ServiceTracker` / `ComponentContext` | OSGi API used directly | 289 files |
| ConfigAdmin / `@Designate` / `@Modified` | config via `etc/*.cfg` | 81 files |
| JAX-RS (`@Path`) | `javax.ws.rs` | 132 files (168 import javax.ws.rs) |
| Servlets / filters | `javax.servlet` | 19 classes (169 files import javax.servlet) |
| JPA | EclipseLink 2.7, `javax.persistence` | 47 `@Entity` files, 55 files with named queries, 25 `persistence.xml` |
| JAXB | `javax.xml.bind` | 190 files |
| Spring / Spring Security | security | 38 / 34 files |
| Quartz | 1.8.5 | 17 files |
| Tests | JUnit 4 (368 files), EasyMock (210), no Mockito | |

- There is **zero** `jakarta.*` in the code. Quarkus 3+ is jakarta-only, so the javax→jakarta rename touches
  roughly 500+ files. It is mechanical (OpenRewrite `JavaxMigrationToJakarta`) and should be done first, on its own.
- No JMS/ActiveMQ is left (0 files). The `-remote` modules (about 35 HTTP proxies between nodes) and the domain
  logic (workflow, mediapackage, ingest, ...) are plain Java and can stay.

### 1.2 Mapping by area

#### Platform and runtime: replace with Quarkus core

| Opencast | Used by | Recommendation |
|---|---|---|
| OSGi DS (`org.osgi.service.component*`, `osgi.core`) | ~100–160 modules | `quarkus-arc` (CDI). `@Component`→`@ApplicationScoped`, `@Reference`→`@Inject`, `@Activate`→`@PostConstruct` or `@Observes StartupEvent`. Multi-cardinality references (e.g. workflow operation handlers) become `@Inject @All List<T>` or `Instance<T>`. |
| `org.osgi.service.cm` / metatype | 54 modules | MicroProfile Config / `@ConfigMapping`. A small custom `ConfigSource` that loads `etc/*.cfg` keeps the ops-facing contract. |
| Felix FileInstall | 11 modules | No Quarkus equivalent. Write one directory-watcher service (JDK `WatchService`) and keep the existing `ArtifactInstaller` implementations (workflows, ACLs, encoding profiles, email templates, list providers). |
| Karaf shell/features, `plugin-manager` | 2 modules + assemblies | Drop. `MaintenanceCommand` → `quarkus-picocli` or REST. Optional "plugin features" → build-time config (`@IfBuildProperty`, Maven profiles). |
| OSGi HTTP whiteboard, Pax Web, Jetty | 8 modules | `quarkus-vertx-http`; static resources in `META-INF/resources`. |
| CXF, Aries JAX-RS, Jersey (tests) | kernel, `rest-test-environment` | `quarkus-rest`. Blocking methods run on worker threads by default, so existing synchronous endpoints should work unchanged. |
| `javax.servlet` | 19 servlet/filter classes | `quarkus-undertow` keeps `HttpServlet` and `Filter` code (minimal change). Convert to JAX-RS or Vert.x filters over time. |
| slf4j-api (169 modules), **slf4j-reload4j (69 modules)**, commons-logging | everywhere | Keep slf4j-api (JBoss log manager bridges it). **Remove every slf4j-reload4j dependency.** Log4j config → `quarkus.log.*`. |
| commons-fileupload | 7 modules / 12 files | Quarkus REST multipart (`@RestForm FileUpload`). |
| Swagger annotations, `runtime-info-openapi-ui`, swagger-ui-dist | 3 modules | `quarkus-smallrye-openapi` (includes Swagger UI). It reads MicroProfile OpenAPI annotations, so convert the `io.swagger` annotations. `runtime-info-openapi-ui` goes away. |

#### Persistence (largest real change)

| Opencast | Recommendation |
|---|---|
| EclipseLink 2.7.15 (JPA 2.2), 25 persistence units | Quarkus supports **Hibernate ORM**, not EclipseLink. Use `quarkus-hibernate-orm`. Most JPQL/named queries carry over. Review the 7 files using `org.eclipse.persistence` APIs (asset-manager-impl, common, lifecycle-management-impl, serviceregistry) and any EclipseLink hints/converters. Start with one persistence unit listing all entity packages. Opencast already wraps access in `DBSession`/`DBSessionFactory`, which limits the blast radius. |
| c3p0, mchange, `db` module `Activator` | `quarkus-agroal` + JTA. The `db` module mostly disappears into `quarkus.datasource.*`. |
| MariaDB / PostgreSQL / H2 drivers | `quarkus-jdbc-mariadb`, `-postgresql`, `-h2`. |
| Schema via `eclipselink.ddl-generation=create-tables` (no migration tool) | Add `quarkus-flyway` (or Liquibase) with a baseline of the current schema. Do not rely on Hibernate `update` in production. |
| H2 for tests, docker-compose for dev dependencies | Quarkus Dev Services start the DB (and OpenSearch) automatically. |

#### Search

| Opencast | Recommendation |
|---|---|
| OpenSearch 3.8 **high-level REST client** plus about 8 server/plugin artifacts, reactor, hppc, snakeyaml, httpcore5, tools.jackson (`elasticsearch-impl`) | Quarkiverse `quarkus-opensearch-java-client` (see correction in Part 3). The high-level client is deprecated and not available through the extension, so port to `opensearch-java`. Keep it confined to `elasticsearch-impl`. Drop the server-side artifacts if nothing needs them (to verify). |
| Lucene 10 (`search-service-*`) | Keep as a plain library. |

#### Security (second-largest change)

Spring Security 5.7 runs the whole filter chain. `etc/security/mh_default_org.xml` has about 300
`intercept-url` rules plus custom filters, remember-me, CAS, LDAP, LTI, JWT and Shibboleth.

| Opencast | Recommendation |
|---|---|
| spring-security-web/config/core | `quarkus-spring-security` only supports a subset of role-based annotations (e.g. `@Secured`), not the filter chain. Use Quarkus Security: a custom `HttpAuthenticationMechanism` and `IdentityProvider` backed by the existing user directory, plus a custom `HttpSecurityPolicy` that reads the existing URL→role patterns, so the ~300 rules stay data. |
| spring-security-crypto (`CustomPasswordEncoder`) | Keep standalone (no Spring container needed) or use `quarkus-elytron-security-common`'s `BcryptUtil`. |
| spring-ldap, spring-security-ldap (`security-ldap`, `userdirectory-ldap`) | Keep `spring-ldap-core` as a plain library, or `quarkus-elytron-security-ldap` for authentication. Decide after reading the group/role lookup code. |
| JWT: nimbus-jose-jwt, tink | `quarkus-smallrye-jwt` or `quarkus-oidc` if the flow fits, otherwise keep nimbus. (No tink imports were found in `security-jwt`.) |
| CAS, Shibboleth, AAI | OIDC through a broker if the IdP allows. Shibboleth/AAI are header-based, so a small `HttpAuthenticationMechanism` works. There is no Quarkiverse SAML extension. No direct `org.jasig.cas` imports exist in the Java code. |
| LTI 1.1 (basiclti-util) | Keep the concept, replace the library (see Part 2) and reimplement the filter. |

#### Scheduling, mail, metrics

| Opencast | Recommendation |
|---|---|
| Quartz 1.8.5 (ServiceMix bundle) | `quarkus-quartz` (Quartz 2.x, JDBC clustered store for multi-node). `quarkus-scheduler` suffices for simple cron jobs. |
| jakarta.mail 1.6.8 (`SmtpService`, notification operation; 3 files) | `quarkus-mailer`. Keep **Freemarker** for the user-editable `etc/email` templates (Qute would break them). |
| Prometheus `simpleclient*` (`metrics-exporter`) | `quarkus-micrometer-registry-prometheus`; the module can go. |
| `runtime-info` health/info | `quarkus-smallrye-health`. |
| Caffeine (graphql) | `quarkus-cache` (optional). |

#### Cloud and third-party integrations

| Opencast | Recommendation |
|---|---|
| AWS SDK v1 (ServiceMix bundle 1.12.x), 3 modules / 7 files | Port to SDK v2. Quarkiverse `quarkus-amazon-s3` for S3; **no Auto Scaling or EC2 extension exists**, so use the plain SDK v2 `autoscaling` jar for `termination-state-aws`. |
| Google API client, oauth-client-jetty, Felix http bundle (YouTube publication) | Plain jars; drop the Jetty/Felix pieces. Low priority. |
| influxdb-java, Matomo | Keep. |
| Batik (~20 artifacts), Rhino, xmlgraphics (`cover-image-impl`) | Keep as plain jars (JVM mode). Native would need `quarkus-awt`. |
| graphql-java 21.5, graphql-java-annotations, extended-scalars | `quarkus-smallrye-graphql` is the natural fit but a rewrite of the annotation model. Defer. |
| Brightspace SDK, Moodle, Canvas, Sakai, Stud.IP | Plain HTTP + JSON. Keep. |

#### Data formats and utility libraries: mostly keep

| Library | Spread | Recommendation |
|---|---|---|
| JSON: Gson (46 modules), json-simple (31), Jettison (8), Jackson (7) | four libraries in parallel | Do not unify during the port. Keep Gson. `quarkus-rest-jackson` for new endpoints. Replace Jettison with Jackson + JAXB module. json-simple is a later cleanup. |
| JAXB (jaxb-api, jaxb-runtime), jakarta.xml.ws | 190 files | `quarkus-jaxb` + `quarkus-rest-jaxb`. Expect small behaviour differences. Drop `jakarta.xml.ws-api` unless used. |
| Apache HttpClient 4.5 (+ `-osgi`) | 57 modules / 106 files | Phase 1: replace `httpclient-osgi`/`httpcore-osgi` with plain artifacts, keep `TrustedHttpClient` (custom digest auth between nodes). Phase 2 (optional): `quarkus-rest-client`. |
| Guava, commons-lang3 (126 modules), commons-io, collections4, codec, csv, text, compress | everywhere | Keep. |
| Joda-Time (9 modules), threeten-extra | | Keep; migrate to `java.time` later. |
| ical4j, Saxon-HE, ANTLR4, freemarker | | Keep. |
| TrueZIP (`common`) | | Replace (see Part 2). |

#### Frontends and tests

- `engage-ui`, `paella-player-8`, `graphql-ui`, `runtime-info-ui`, `lti` use frontend-maven-plugin. Simplest:
  serve built assets from `META-INF/resources`. Alternative: Quarkiverse Quinoa.
- JUnit 4 (114 modules) and EasyMock (85 modules): plain unit tests do not need Quarkus; use the Vintage engine.
  `rest-test-environment` (Jetty + Jersey, ~10 modules) becomes `@QuarkusTest`. rest-assured, hamcrest and xmlunit
  already work.

### 1.3 Suggested order

1. javax→jakarta migration in place, plus the JAXB/servlet/JPA/mail library updates.
2. Quarkus skeleton: config, logging, Agroal, Hibernate. Move leaf modules first (`common`, `mediapackage`,
   `dublincore`, `mpeg7`).
3. DS→CDI module by module, starting with `*-api`/`*-impl`/`*-remote` triples. Add Jandex indexing to every
   module jar so Quarkus discovers beans in dependencies.
4. Persistence: Hibernate with a single unit, Flyway baseline, EclipseLink-specific bits.
5. Security (largest design task) once the REST layer runs.
6. Search (OpenSearch client), scheduling (Quartz 2), AWS v2, mail.
7. Cleanup: slf4j-reload4j, json-simple, TrueZIP, OSGi helper modules.

### 1.4 Early risks

- Dynamic OSGi behaviour: `RestServiceTracker`, workflow operation handlers registering at runtime. CDI beans are
  fixed at build time.
- Distributed configuration: operators edit `etc/*.cfg` on running systems. Decide whether that contract survives.
- Multi-node behaviour: service registry and job dispatcher rely on JPA and Quartz. Test clustered Quartz and
  Hibernate early.
- EclipseLink→Hibernate query semantics: run the existing DB tests against the new provider before porting more.

---

## Part 2: Outdated dependencies, and how hard they are to replace

Pins are from the root `pom.xml` and `feature.xml`; "latest" is from Maven Central on 2026-10-15.

### 2.1 Disappear with the Karaf/CXF/OSGi stack (no replacement needed)

- commons-lang 2.6 (the `feature.xml` comment says it is unused), commons-collections 3.2.2, commons-beanutils 1.9.4
  (no imports found in code)
- ehcache 2.6.11 (only in the CAS feature)
- cglib, wsdl4j, xalan, xerces, javax-inject, aopalliance bundles (optional CXF imports; comments in `feature.xml`
  say they have no Opencast users)
- `oauth-provider` 2010 (no `net.oauth` imports in the code)
- CXF 3.6.12 (only 2 files use it directly: `kernel`, `ingest-service-impl`) and Jersey 2.29.1 (1 test-harness file)

### 2.2 Mechanical upgrades (no or tiny code change)

| Library | Now → latest | Notes |
|---|---|---|
| Jackson | 2.22.2 → 2.22.3 | Quarkus manages it |
| Gson | 2.13.2 → 2.14.0 | |
| Guava | 33.3.1 → 33.7.2 | |
| commons-codec / commons-compress | 1.22.1 → 1.23.0 / 1.27.1 → 1.28.0 | |
| joda-time | 2.14.0 → 2.15.0 | |
| Caffeine | 3.2.2 → 3.3.1 | |
| Freemarker | 2.3.32 → 2.3.35 | |
| Bouncy Castle | 1.78.1 → 1.86 | no direct Java use found |
| Tink | 1.16.0 → 1.23.0 | no imports in `security-jwt`; likely removable |
| nimbus-jose-jwt | 10.4.2 → 10.10 | 9 files in `security-jwt` |
| influxdb-java | 2.15 → 2.25 | 3 files |
| Batik | 1.17 → 1.19 | visually test cover-image rendering |
| EasyMock / rest-assured | 5.5.0 → 5.7.0 / 6.0.1 → 6.1.0 | |
| H2 (tests) | 2.2.220 → 2.5.x | 26 modules; watch SQL differences |
| ical4j | 4.3.0 → 4.4.0 | |
| ANTLR 4.13.2, cron-utils 9.2.1 | current | |

### 2.3 Moderate, localized rewrites

| Library | Effort | Details |
|---|---|---|
| **Quartz 1.8.5 → 2.5.2** | Medium | 11 modules, ~17 files. 1.x-only API: `new JobDetail(name, group, class)` in ~10 job classes; `TriggerUtils.makeXTrigger()` in 4 files. Quartz 2 uses `JobBuilder`/`TriggerBuilder`. Mechanical but needs per-job testing. |
| **AWS SDK v1 → v2** | Medium | 3 modules (`asset-manager-storage-aws`, `distribution-service-aws-s3`, `termination-state-aws`), 7 files: `TransferManager`/`Upload`, tagging, restore, versioning, presigned URLs, Auto Scaling lifecycle hooks (2 files). The Quarkiverse S3 Transfer Manager extension is **async only**. |
| **TrueZIP (`de.schlichtherle.io`)** | Small–medium | Old 6.x API in `ZipUtil`, `IoSupport` (+ 2 tests). Replace with `java.util.zip` / commons-compress. |
| **basiclti-util 1.2.0 (LTI 1.1)** | Small–medium | One file, `Lti11AuthenticationFilter`. The library's pom pulls in `servlet-api` 2.5 and `jackson-mapper-asl` 1.9.3 and has no newer release. Replace with a small OAuth 1.0 HMAC-SHA1 verifier. Security-sensitive; test carefully. |
| **google-api-client 1.22.0 / YouTube v3-rev183 (2017)** | Medium | `publication-service-youtube-v3` only. Latest: 2.9.1 / v3-rev20261012-2.0.0. Expect auth/flow changes. |
| **OpenSearch high-level client → `opensearch-java`** | Medium | `RestHighLevelClient` is only imported in `elasticsearch-impl`, but request types are used in `elasticsearch-index` and the search modules. Also trim pulled-in server artifacts (hppc 0.8.1, plugin clients, reactor). |
| **graphql-java 21.5 → 26.1** | Medium–large | graphql-java-annotations has had no release since 21.5. Upgrading the core is easy, the annotation layer is the risk. The `graphql` module has 159 files. Rewrite to `quarkus-smallrye-graphql` or freeze it. |
| **Spring 5.3 / Spring Security 5.7 (EOL)** | Large (design) | Library use in `kernel`, `security-*`, `userdirectory*`. `UserDetails`/`UserDetailsService`/`GrantedAuthority` appear in ~8 files each, plus SpEL (3 files) and ~15 filter classes. Spring Security 6 is the jakarta line. Core, crypto and LDAP parts can run as plain libraries, the web filter chain cannot be reused. Treat as part of the security redesign. |
| **jboss-xacml 2.0.5.final** | Needs a spike | One file (`XACMLUtils`) in `authorization-xacml`. Dead project built on `javax.xml.bind`, so it conflicts with JAXB 4. I could not find a newer release on Central. Options: isolate it, or replace it with an XACML model library / hand-written JAXB. The XACML ACL format must not change. |

### 2.4 Large, low value per effort

| Library | Details | Recommendation |
|---|---|---|
| **Apache HttpClient 4.5.14** | End of the 4.x line (last release Dec 2022). 105 files import `org.apache.http`; `TrustedHttpClient` is used in 53. HttpClient 5 changes packages and the response model. | Do not migrate as part of the port. If wanted later, put your own interface over `TrustedHttpClient` first. |
| **json-simple 1.1.1** | Unmaintained since 2012. 108 files, 31 modules. | Keep; migrate opportunistically. |
| **jakarta migration** (servlet 3.1, JAX-RS 2.1, JAXB 2.3, JPA 2.2, activation 1.2.1, mail 1.6.8, annotation 1.3.5) | ~500+ files, mechanical | The one forced upgrade. OpenRewrite `JavaxMigrationToJakarta`. |
| **JUnit 4.13.2** | 368 files | Vintage engine now, OpenRewrite JUnit 4→5 later. |

### 2.5 Needs a Quarkus-side decision rather than a version bump

- EclipseLink 2.7.15 → Hibernate ORM (EclipseLink 5.x exists at 5.0.3-RC1, but Quarkus only supports Hibernate).
- c3p0 → Agroal; slf4j-reload4j (2.0.16) → remove (69 modules).
- Spring Security CAS bundle (5.7.12_4; ServiceMix latest 5.8.16_1): only the `security-cas*` modules. Decide with
  the SSO plan.

### 2.6 Suggested next steps

1. Decide the Quarkus target (Part 3).
2. Delete the unused stack bundles (2.1) and the slf4j-reload4j dependencies. No Quarkus work needed.
3. Do the cheap upgrades (2.2) in the current Opencast build.
4. One-day spike on **jboss-xacml**, since it can block the JAXB move.
5. Port **Quartz** and **AWS SDK** next, before the Spring Security redesign.

---

## Part 3: Quarkus/Quarkiverse extension check, and the 3.40 vs 4.0 decision

### 3.1 Corrections to the first overview

1. **OpenSearch.** The Quarkiverse extension's current line (3.4.3, 2026-07) documents `opensearch-java` as the
   only supported client; the deprecated REST clients were removed. It needs JDK 21 and has Dev Services (default
   image OpenSearch 3.3.2). The `RestHighLevelClient` code therefore has to be ported.
2. **AWS Auto Scaling/EC2.** Confirmed missing from Quarkiverse Amazon Services and from Central. Use the plain
   SDK v2 jars. S3 is covered by `quarkus-amazon-s3` (4.0.0.Beta2, 2026-10-11).
3. **SAML.** No Quarkiverse SAML extension was found. Red Hat's Quarkus docs recommend an OIDC broker (e.g.
   Keycloak) in front of a SAML IdP.

### 3.2 Extension status

All of these exist and were released recently on Central. API compatibility was not tested.

| Artifact | Status |
|---|---|
| `quarkus-arc`, `-rest`, `-rest-jackson`, `-rest-jaxb`, `-rest-client`, `-jaxb`, `-undertow`, `-hibernate-orm`, `-agroal`, `-jdbc-*`, `-flyway`, `-liquibase`, `-quartz`, `-scheduler`, `-mailer`, `-micrometer-registry-prometheus`, `-smallrye-*`, `-oidc`, `-elytron-security-*`, `-picocli`, `-cache`, `-awt`, `-qute`, `-apache-httpclient` | Current: 4.0.0.Beta1; latest stable 3.40.1 |
| `quarkus-spring-security`, `quarkus-spring-di` | Still shipped. The Spring Security guide still describes only a subset of role-based annotations. |
| `quarkus-junit5-mockito` | Latest 3.40.1. In Quarkus 4 it is renamed `quarkus-junit-mockito` (old names keep working for now). |
| Quarkiverse `quarkus-opensearch-java-client` | 3.4.3 (2026-07), active |
| Quarkiverse `quarkus-amazon-s3` | 4.0.0.Beta2 (2026-10-11), active |
| Quarkiverse `quarkus-quinoa` | 2.9.2 (2026-09) |
| Quarkiverse `quarkus-web-bundler` | 3.0.0 (2026-10) |
| Quarkiverse `quarkus-freemarker` | 2.0.0.Beta1 (2026-10); optional replacement for the raw jar |
| Quarkiverse `quarkus-cxf` | Active (4.0.0.Beta1) but for SOAP; not needed (Opencast only uses CXF as a JAX-RS runtime) |
| Quarkiverse `quarkus-lucene` | Last release 2023-09, stale; use Lucene as a plain library |
| Quarkiverse InfluxDB, LDAP, SAML | Not found on Central under the names tried |

### 3.3 What 3.40 LTS is

- Direct continuation of 3.39; new LTS, supported 12 months (to roughly autumn 2027). Previous LTS streams: 3.33
  (still maintained) and 3.27 (final maintenance release just published).
- A mailing-list snippet said 3.40 is the last feature release of Quarkus 3 (secondhand, not confirmed).
- Hibernate ORM 7.x (7.4 as of 3.37; exact 3.40 version not found), Jackson 2.

### 3.4 What Quarkus 4.0 changes

Quarkus 4.0.0.Beta1 was released 2026-09-30/10-01; the final release is planned for the **end of November 2026**.

Baseline: Java 21 minimum (Java 25 recommended; Opencast is already on 21), Jakarta REST 4, Jakarta Persistence
4.0, CDI 5.0, Vert.x 5, Netty 4.2, UBI 10 container images.

| Area | Change | Opencast impact |
|---|---|---|
| Jackson 3 | `com.fasterxml.jackson.core/.databind` → `tools.jackson.*`; annotations stay. `ObjectMapper` → `JsonMapper`; customizers change; defaults flip (trailing tokens and null-for-primitives now fail). | Small: Opencast mostly uses Gson/json-simple. ~20 files use Jackson (graphql, playlists, lifecycle-management, workflow-service-api, brightspace, security-cas wrapper). The JAXB-annotations Jackson module (3 modules) needs a Jackson 3 equivalent check. |
| Hibernate ORM 8 | `QueryHints`, `org.hibernate.transform`, `Session.replicate` removed; `@GenericGenerator` changes; `get()` on missing entity throws; flush ordering can change; stricter query result typing; `java.time` goes straight to JDBC; config keys renamed (`database.generation` → `schema-management.*`). | Largest risk; lands on the EclipseLink port. Review the 47 entities and 55 files with named queries for strict typing, ID generators and date handling. |
| Minimum DB versions | PostgreSQL 16, MariaDB 11.4, MySQL 8.4 (override with `quarkus.datasource.db-version`) | Operational: find out which DB versions adopters run. |
| Config renames | Deprecated 3.x keys removed: `quarkus.log.console.enable` → `.enabled`, JSON log keys, Mailer `ssl`/`key-store` → `tls` + TLS registry, `swagger-ui.enable`, HTTP SSL keys, REST client proxy keys | Mechanical; `quarkus update` and OpenRewrite handle most. |
| HTTP | `;` no longer a query-parameter delimiter (flag restores it); server endpoints cannot return REST Client `Response`/`RestResponse` | Check for matrix-style URLs and such endpoints. Probably small. |
| Micrometer/Prometheus | Prometheus client 1.x; renamed metrics (e.g. `jvm_info_total` → `jvm_total`); OTel defaults change (OTLP http/protobuf on 4318, 10% sampling) | Dashboards/alerts need updating, if you keep any. |
| Test artifacts | `quarkus-junit5` → `quarkus-junit`, `quarkus-junit5-mockito` → `quarkus-junit-mockito` | Trivial |
| CDI | `@DefaultBean` deprecated → `@Reserve` | Only if used |
| Flyway | Upgraded to 13.x (Jackson 3) | None expected |

**Not documented in the migration guide:** Undertow, Quartz, JAXB, Agroal, Spring compatibility extensions. All have
4.0.0.Beta1 artifacts on Central, so none were dropped, but "not mentioned" is not "unchanged".

### 3.5 Ecosystem readiness

Core extensions are published for 4.0.0.Beta1. Quarkiverse Amazon Services (4.0.0.Beta2), CXF, JGit and Freemarker
(2.0.0.Beta1) are already on the Quarkus 4 line. **Quarkus 4 support for the OpenSearch extension could not be
confirmed**: its latest release is 3.4.3 and its release notes reference Quarkus 3.x only. Quinoa (2.9.2) and
web-bundler (3.0.0) need the same check. This is the most likely thing to keep you on 3.40.

### 3.6 Recommendation

1. **Start on 3.40.x (LTS)** for the skeleton and spikes. Betas can still move, and the LTS is the stable fallback.
2. **From day one, add a CI job that builds and tests against 4.0.0.Beta1** (later the RCs), allowed to fail at
   first. It shows early which Quarkiverse extensions block you and which of your code breaks.
3. **Switch to 4.0 final before the bulk port**, i.e. before the DS→CDI conversion, the Hibernate/JPA port and the
   security work. Those are the areas Hibernate 8 and Jackson 3 touch; doing the JPA port once on ORM 8 is cheaper
   than doing it on ORM 7 and again later.
4. **Stay on 3.40 instead** if, when 4.0 final ships, the OpenSearch (or another required) extension is not ready.
   The LTS gives about a year, so there is no deadline pressure.

### 3.7 Keeping the jump cheap in either case

- Use only non-deprecated 3.x APIs and config keys. Quarkus 4 removes what 3.x deprecated. Treat startup warnings
  about unrecognised or deprecated config keys as bugs.
- Stick to plain Jakarta Persistence: no Hibernate-specific APIs, Panache, `@GenericGenerator` or `QueryHints`.
  Own the schema with Flyway so DDL generation changes do not matter. Set `db-version` explicitly.
- Isolate Jackson behind a small utility or the REST layer; avoid `ObjectMapperCustomizer`s and widespread
  `ObjectMapper` injection. Continue to use Gson for existing code.
- Use the TLS registry and the new key names from the start for Mailer, HTTP SSL and REST client proxies.
- Manage versions through the Quarkus BOM only, with one `quarkus.platform.version` property and no Opencast-side
  pins for anything the BOM manages.
- Run `quarkus update` early; the 3.40 announcement says it works from any Quarkus version. OpenRewrite has Quarkus
  4 recipes (including Jackson 3 and Hibernate property renames).

---

## Sources

- Quarkus blog: https://quarkus.io/blog/
- Quarkus 4.0.0.Beta1 released: https://quarkus.io/blog/quarkus-4-0-0-beta1-released/
- Quarkus 4.0 migration guide: https://github.com/quarkusio/quarkus/wiki/Migration-Guide-4.0
- Quarkus 3.40 LTS announcement: https://quarkus.io/blog/quarkus-3-40-released/
- Quarkus 3.37 release notes: https://quarkus.io/blog/quarkus-3-37-released/
- Quarkus Spring Security guide (3.40): https://quarkus.io/version/3.40/guides/spring-security/
- Quarkiverse Amazon Services: https://docs.quarkiverse.io/quarkus-amazon-services/dev/index.html
- Amazon S3 extension: https://docs.quarkiverse.io/quarkus-amazon-services/dev/amazon-s3.html
- Quarkiverse OpenSearch: https://docs.quarkiverse.io/quarkus-opensearch/dev/index.html
- Quarkiverse OpenSearch releases: https://github.com/quarkiverse/quarkus-opensearch/releases
- OpenRewrite Quarkus 4.0.0 recipes: https://docs.openrewrite.org/recipes/quarkus/migratetoquarkus_v4_0_0
- Red Hat: OIDC/SAML identity broker: https://docs.redhat.com/ja/documentation/red_hat_build_of_quarkus/3.20/html/openid_connect_oidc_authentication/oidc-saml-broker
- Maven Central metadata (versions and release dates), queried 2026-10-15
