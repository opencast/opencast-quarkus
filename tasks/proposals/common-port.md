# Proposal: open points of the `common` port (P0-7)

Status: **proposal**, decisions needed from a human. The port itself is done and continues without them.

## 1. `message-broker-api` waits for `dublincore` and `workspace-api`
The task asks for `message-broker-api`, but it imports `DublinCoreCatalog` & co. (`dublincore`, layer 2, 6.2k lines, itself
dependent on `metadata-api`, `list-providers-api`) and `Workspace` (`workspace-api`). Porting those is not part of P0-7.
The sources are ported (`skeleton/modules/message-broker-api`) and compile in a scratch build, but the subproject is **not in
the root `<modules>`**, otherwise the reactor would not resolve.
* Option A (recommended): leave it as is, add it to the reactor when `workspace-api` (small, `copy`) and `dublincore` are in.
* Option B: port `workspace-api` now (289 lines, only needs `common`) and split `message-broker-api`'s use of Dublin Core
  into the `dublincore` port.
Also for the `dublincore` port: it uses `javax.annotation.Nonnull` (jsr305); the banned-API check rejects the package.
`jakarta.annotation` has no `Nonnull`; decide between removing the annotations and a small project annotation.

## 2. `common-jpa-impl` overlaps with `serviceregistry-impl` (P0-8)
`common-jpa-impl` (ported with the jakarta rename only) contains the job and service registry entities. `serviceregistry-impl`
(P0-8) has its own reworked copies in another package with the same entity names (`Job`, `ServiceRegistration`,
`HostRegistration`, `DispatchLock`). Both in one persistence unit fail. Recommended: once the P0-8 mapping is accepted, drop
the job and service registry entities from `common-jpa-impl` and keep the security entities (`JpaUser`, `JpaGroup`,
`JpaOrganization`, `JpaRole`, `JpaUserReference`) there for `userdirectory` (identity layer, deferred, ADR-0008).
The `JpaJob` association fix (`@ManyToOne` for `parentJob` and `rootJob`, in both copies) is a persistence mapping change
and needs the human sign-off that SPEC section 9 asks for.

## 3. Versions of libraries that the BOM does not manage belong into the parent
Pinned per subproject for now (I may only touch the `<modules>` list): jettison 1.5.7, freemarker 2.3.32, joda-time 2.14.0,
json-simple 1.1.1; tests: JUnit 4.13.2, EasyMock 5.5.0, XMLUnit 1.6, xml-matchers 1.0-RC1, json-path / xml-path 6.0.1,
Saxon-HE 9.6.0-4. Recommended: move them into `modules/parent` `dependencyManagement` (values from `opencast/pom.xml`).
The internal subprojects `opencast-common`, `-common-jpa-impl`, `-security-stub`, `-message-broker-api` also belong there.

## 4. The package check is a test in `common`, not a build rule
`PackageDependencyTest` uses `jdeps` from the JDK because ArchUnit is neither in the Quarkus BOM nor in the dependency
analysis (ADR-0011, SPEC section 9). Recommended: keep it; if the check should run for every subproject, lift
`PackageGraph` / the banned-API part into `build-tools` or a test-support artifact (the banned prefixes duplicate the
Enforcer list). ArchUnit would need a decision of its own.

## 5. `OsgiUtil` keeps its name
The Dictionary / Map helpers (`getOptCfg...`) are used by ~65 modules. Renaming (for example to `ConfigUtil`) would touch
all of them; recommended: rename together with the playbook for config-bound services, after the first
`@ConfigMapping` conversions show which helpers are still needed.

## 6. `StaticResource` (servlet)
Kept (jakarta servlet, `provided` scope) because the UIs are not decided; if static UIs move to `META-INF/resources`
(SPEC question 7) the class and its `jakarta.servlet-api` dependency can go.
