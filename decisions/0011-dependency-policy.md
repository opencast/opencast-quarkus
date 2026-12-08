# ADR-0011: Dependency policy

Status: **Accepted 2026-10-21**

Human guidance on rule 9: be pragmatic. A small dependency (or exemption from the ban list) that is needed to make a module work
is allowed once it is recorded (ledger notes or a proposal file). Only a big addition, or a choice between alternatives with
real trade-offs, goes to a human. The ban list is a checkpoint, not a wall.

## Decision
Details and reasoning are in [../dependency-analysis.md](../dependency-analysis.md). Summary:

1. **Use Quarkus and Quarkiverse where they cover a need**; keep plain libraries where they work unchanged.
2. **Quarkus BOM first.** Do not pin versions of artifacts the BOM manages; check with `dependency:tree` after import.
3. **Banned in finished modules:** OSGi APIs, `javax.*` (except JDK ones), Spring, slf4j bindings (slf4j-reload4j),
   commons-lang 2, commons-collections 3, Felix, Karaf, CXF, Jersey, c3p0, EclipseLink.
4. **Replace now (needed by the port):** OSGi DS → CDI, JAX-RS runtime → Quarkus REST, EclipseLink → Hibernate,
   c3p0 → Agroal, Quartz 1.x → `quarkus-quartz`, jakarta namespaces, Prometheus simpleclient → Micrometer, logging.
5. **Replace when its module is ported (localized):** AWS SDK v1 → v2 (no Auto Scaling extension; use the SDK jar),
   OpenSearch high-level client → `opensearch-java`, TrueZIP → JDK / commons-compress, basiclti-util → small OAuth1
   verifier, Google YouTube client → current 2.x.
6. **Keep:** Gson, json-simple (cleanup later), Jettison until replaced by Jackson, Guava, commons-*, Joda-Time,
   ical4j, Saxon, ANTLR, Batik, Lucene, Freemarker (user-edited email templates), Apache HttpClient 4.5 (for now).
7. **Needs a spike before its module is ported:** `jboss-xacml` (javax-JAXB, unmaintained).
8. **Deferred with the auth layer:** Spring Security, spring-ldap, CAS, nimbus / tink (JWT), LTI OAuth.
9. New dependencies: a small one that is needed to make a module work is allowed once it is recorded (see the guidance at
   the top); a big addition or a real trade-off between alternatives needs a human decision (spec section 9).
