# 07 – What belongs in core, api/impl split, dependency rule

## What can go into `core/`?

Question: the security layer (and later Opencast's `kernel` and `common`) is used by almost every
module – should such code go into `core/`?

Answer: no – the deciding question is not *how widely* code is used but *whether other modules
compile against it*. `core/` is only compiled into the distributions at the end of the build;
library modules can never import from it.

**Rule of thumb:** something goes into `core/` only if no other module needs to import it **and**
(1) Quarkus only accepts it from the application's own classes (`@UserDefinition`) or (2) it is
application-wide configuration.

**Pattern:** the API lives in a library, only the part Quarkus requires lives in `core/`
(`authentication-api: User` interface ← `core: JpaUser implements User`).

## The api/impl split

| Module | Content |
|---|---|
| `authentication-api` | `User` |
| `authentication-impl` | `OpencastAuthenticationMechanism`; quarkus-security-jpa; packages `basic`, `oidc`, `roles` (empty, for later) |
| `tenant-api` | `OrganizationIdHeader`, `TenantDatabase`, `TenantConnectionCatalog`, `RequestTenant` |
| `tenant-impl` | `PreAuthenticationTenantFilter`, `RoutingContextTenantResolver`, `RoutingTenantResolutionContext`, `OrganizationResolver`, `OrmTenantResolver`, `DatabaseTenantConnectionCatalog`, `TenantDatabaseEntry`, `VertxRequestTenant`, `ProgrammaticTenantConnectionResolver`, `UnknownTenantException` |
| `core/` | `JpaUser implements User` (`@UserDefinition`) |

Not split: `database` (the entities are the data model itself) and `endpoint` (nothing imports
REST resources).

Before splitting, a check showed that no module imported classes of another module, so the split
could not break compilation between modules.

### Rules for -api modules

- **Only interfaces.** Former classes were converted:
  - `OrganizationIdHeader` → interface with the constant `NAME`
  - `TenantDatabase` (record) → interface; the record is now `TenantDatabaseEntry` in tenant-impl
  - `RequestTenant` (static helpers) → interface, injected as a CDI bean
    (`@Inject RequestTenant requestTenant; requestTenant.of(routingContext)`); implementation
    `VertxRequestTenant` in tenant-impl; where the tenant is stored is an implementation detail
  - `UnknownTenantException` → moved to tenant-impl (exceptions cannot be interfaces; only
    tenant-impl throws and handles it)
- **Modules only depend on the -api modules of other modules**, never on -impl modules (prevents
  dependency cycles, keeps implementations exchangeable). Only distributions (`assemblies/dist-*`)
  depend on -impl modules, because they bundle the running application.

### Enforced by Maven

The parent pom runs `maven-enforcer-plugin` (execution `only-api-dependencies`, rule
`bannedDependencies` with `org.opencast-quarkus:*-impl`) in every module. Distributions set
`opencast.allow-impl-dependencies=true`. Verified both ways: normal build passes (rule runs in all
library modules, skipped in `dist-allinone`); a temporary `tenant-impl` dependency in `endpoint`
fails the build with the rule's message.

## Pitfall found: entity name for quarkus-security-jpa

When `core/User` was renamed to `JpaUser`, the old entity name was kept with
`@Entity(name = "User")`. quarkus-security-jpa builds its login query from the **class name**
(`FROM JpaUser`) and ignores a custom entity name → "Could not resolve root entity 'JpaUser'".
Fixed by using the default entity name.

