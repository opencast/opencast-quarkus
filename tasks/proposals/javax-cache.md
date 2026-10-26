# Proposal: exempt `javax.cache:cache-api` from the banned-dependency rule

**Found in:** P0-8 (persistence). **ACCEPTED 2026-10-15** (human: "if we need it we need it"; option 1). Was: needs a human decision (changes the build rule of ADR-0011).

**Problem.** `quarkus-hibernate-orm` depends on `hibernate-jcache` and `javax.cache:cache-api` (the JSR-107 API, whose
package is still `javax.cache`). The enforcer rule bans `javax.*:*`, so every module with Hibernate fails `validate`.
Excluding `hibernate-jcache` makes Quarkus fail at startup (`NoClassDefFoundError: JCacheRegionFactory`), even with the
second-level cache off. `caffeine:jcache` additionally pulls the OSGi annotations (`org.osgi:*`); those are
annotations only and are excluded on the dependency in `persistence/pom.xml` without harm.

**Options.**
1. Exempt `javax.cache:cache-api` in `modules/parent/pom.xml` (add an `<includes>` entry to the `bannedDependencies`
   rule; `javax.cache` is not an EE package, JSR-107 simply never moved). **Recommended.**
2. Keep per-module exemptions (what P0-8 does now in `persistence` and `serviceregistry-impl`); every module and
   distribution depending on persistence needs the same lines, which does not scale.
3. Drop Hibernate for a different JPA provider: not realistic.

**Impact.** None on the runtime. Related: the same mechanism is used for `javax.inject` / `javax.annotation-api` in
test scope (`test-scope-javax.md`, by P0-9).
