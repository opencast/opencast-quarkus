# 06 – Authentication, the `@UserDefinition` problem, assemblies and core

## OpencastAuthenticationMechanism

`modules/authentication-impl`, package `…authentication.core`. It is the place where authentication
methods will be combined later. For now it only delegates to Quarkus' `BasicAuthenticationMechanism`;
quarkus-security-jpa checks the credentials.

- Quarkus' own basic mechanism is off (`quarkus.http.auth.basic=false`), so basic authentication
  only runs through this mechanism.
- It first also resolved the tenant itself; that was removed because `PreAuthenticationTenantFilter`
  already rejects requests without a valid tenant before authentication.

## The `@UserDefinition` problem

After wiring everything, login failed: "requires one or more IdentityProviders supporting …
UsernamePasswordAuthenticationRequest". quarkus-security-jpa generated no identity provider.

Cause (from its build processor): it searches `@UserDefinition` only in the application's own
classes (`ApplicationIndexBuildItem`), never in dependency jars. A Jandex index or
`quarkus.index-dependency` does not change that.

Evidence collected:

- `User` in modules/database (a dependency of the app): no provider.
- Making `database` a dependency of `authentication`, or moving `User` to
  `authentication.basic`: same situation – still a dependency jar.
- A test-only `@UserDefinition` entity in the app module: provider generated, login worked.
- `assemblies/dist-allinone` depending on all modules, without own classes: no provider (Hibernate
  did process `User`, quarkus-security-jpa did not). Positive control with an entity in the dist's
  own sources: `ControlUser__JpaIdentityProviderImpl` generated.

## Options considered

| Option | Outcome |
|---|---|
| `User` in an endpoint module | Rejected: there will be many endpoint modules |
| Hand-written identity provider in a library module | Rejected: no own authentication implementation |
| Elytron JDBC realm (config only) | Not viable: queries one fixed datasource, not tenant-aware |
| One app module, distributions as Maven profiles | Possible; one distribution per Maven run |
| Separate `assemblies/dist-*` + one shared source folder | **Chosen** |

## Assemblies and core (current)

- `assemblies/dist-allinone`: the runnable all-in-one distribution, like Opencast's
  `assemblies/dist-*`. Only module with the `quarkus-maven-plugin` build goal. Added to the root pom
  as profile `dist-allinone` (active by default).
- `core/`: plain source folder (not a Maven module) with `User` (`@UserDefinition`), the central
  `application.properties` and `UserTest`. The parent pom configures `build-helper-maven-plugin`
  once (`opencast.core.directory`); each `dist-*` switches it on and compiles `core` in.
- Result: `User__JpaIdentityProviderImpl` is generated; end-to-end tests in `dist-allinone` pass
  (alice logs in under tenantA, is rejected under tenantB, missing/unknown tenant → 401, …).

Rules that follow from this:

- `core` stays small: only what Quarkus accepts from the application itself, plus app-wide config.
  Reusable code stays in library modules (they can be depended on and tested on their own).
- Every `dist-*` must include the modules `core` compiles against (`authentication`, `database`).
- A `dist-*` must not have its own `src/main/resources/application.properties` (it would collide
  with core's).
- Library modules have no `application.properties`; their tests bring a test configuration.
- `core` is compiled into each distribution: in `dist-allinone` its classes are part of the
  artifact `opencast-quarkus-security-dist-allinone`, in a future `dist-admin` part of
  `opencast-quarkus-security-dist-admin`. Package and class names stay the same.

## Update (2026-11-18, see 07)

`modules/authentication` is now `authentication-api` + `authentication-impl`; the entity in `core/`
is `JpaUser` (implements the `User` interface from `authentication-api`), so the generated provider
is `JpaUser__JpaIdentityProviderImpl`.
