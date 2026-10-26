# Subprojects

Layout (ADR-0002): `modules/parent` holds all technical configuration, every other directory is one Maven subproject
(Maven's term for "module", which would clash with Java modules). Distributions live in `../distributions`.

## Naming
A service `X` is split into `opencast-X-api`, `opencast-X-impl` and `opencast-X-remote` (directories `X-api`, …).
Use the same names as in the module ledger.

## Rules enforced by the build
All of them run in the `validate` phase through the Maven Enforcer plugin configured in `parent/pom.xml`.

1. **Banned dependencies** (ADR-0011), including transitive ones: `org.osgi`, `javax.*`, Spring, slf4j bindings and
   other logging backends, commons-lang 2, commons-collections 3, Felix, Karaf, CXF, Jersey, c3p0, EclipseLink.
   If a library you need pulls one in transitively, exclude it on the dependency; do not weaken the list.
2. **Structure** (ADR-0002, rule `oneImplementationPerApi`, source in `build-tools`):
   * a subproject that is not a distribution must not depend on `-impl` / `-remote` artifacts of the project
     (test scope excepted);
   * a distribution (`<packaging>quarkus</packaging>`) must contain exactly one of `X-impl` / `X-remote` for every
     `X-api` it ends up with. It is a convention check on artifact ids, so keep the naming above. Two different
     implementations of the same API under different names are not detected by it; Quarkus' ambiguous-bean check
     is the second line of defence.

The rules are tested by deliberately broken projects in `../its`, see its README.

## Shared build configuration
* Quarkus platform: one property, `quarkus.platform.version` (ADR-0001). Do not pin versions the BOM manages.
* Jandex index and the enforcer run for every subproject, so `-api` / `-impl` jars are discovered by Quarkus.
* surefire / failsafe use the JBoss log manager; JaCoCo `prepare-agent` and `report` are bound for all subprojects.
  (`@QuarkusTest` coverage additionally needs the `quarkus-jacoco` extension, to be added with the first such test.)
* The internal artifacts that need a version are listed once in the `dependencyManagement` of the parent, so
  subprojects declare them without `<version>`.

## Adding a subproject
1. Create `modules/<name>/pom.xml` with `opencast-parent` as parent (`<relativePath>../parent/pom.xml</relativePath>`).
   No `<build>` section is needed.
2. Add it to `<modules>` in the root `pom.xml` and to the parent's `dependencyManagement`.
3. Add `-impl` / `-remote` artifacts to the distributions that need them.

`example-*` are placeholders demonstrating the api / impl / remote split; delete them (and their entries in the root
pom, the parent and the distributions) when the first real service exists.
