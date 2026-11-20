# Claude session notes

Notes from the Claude Code session (2026-11-11 to 2026-11-18) in which the multi-tenant security
layer of this project was built. The conversation is sorted by topic, roughly in the order the
topics came up.

Paths in the notes are relative to the project root `opencast-quarkus-security/`.

| File | Content |
|------|---------|
| [01-tenant-resolution.md](01-tenant-resolution.md) | Resolving the tenant from the `Organization-Id` header with quarkus-multitenancy |
| [02-tenant-databases.md](02-tenant-databases.md) | From named datasources to programmatic connections to one central tenant master database |
| [03-pre-authentication.md](03-pre-authentication.md) | Resolving the tenant before Quarkus authenticates a request |
| [04-local-databases.md](04-local-databases.md) | compose.yaml, SQL scripts, PostgreSQL 18 |
| [05-users-and-passwords.md](05-users-and-passwords.md) | `User`/`Plant` entities, bcrypt password hashes |
| [06-authentication-and-distributions.md](06-authentication-and-distributions.md) | Basic authentication with quarkus-security-jpa, the `@UserDefinition` problem, `assemblies/` and `core/` |
| [07-api-impl-split.md](07-api-impl-split.md) | What belongs in `core/`, the api/impl split, only interfaces in -api, the enforcer rule |
| [08-header-rename-roles.md](08-header-rename-roles.md) | Header renamed to `Organization-Id`, roles column in the users table |
| [09-tenant-master-persistence-unit.md](09-tenant-master-persistence-unit.md) | Tenant table as entity in its own persistence unit, Jakarta Data `@Find` instead of SQL |
| [decisions.md](decisions.md) | All decisions made so far and why |
| [testing.md](testing.md) | Commands for humans to build, run and test the application |

## Current architecture in one picture

```
HTTP request (Organization-Id: tenantA, Authorization: Basic ...)
   │
   ▼
PreAuthenticationTenantFilter (Vert.x filter, priority 250)        modules/tenant-impl
   │  RoutingContextTenantResolver → OrganizationResolver
   │  (RoutingTenantResolutionContext; checks format + tenant catalog)
   │  invalid/unknown/missing tenant → 401, request ends here
   ▼
Quarkus authentication (priority 200)
   │  OpencastAuthenticationMechanism → BasicAuthenticationMechanism   modules/authentication-impl
   │  quarkus-security-jpa: JpaUser__JpaIdentityProviderImpl (generated from core/JpaUser)
   │  Hibernate → OrmTenantResolver → tenant via RequestTenant         modules/tenant-impl
   │  → ProgrammaticTenantConnectionResolver → pool for tenantA       modules/tenant-impl
   ▼
Quarkus REST (extension's JAX-RS TenantFilter fills TenantContext)
   ▼
Endpoint (e.g. TestEndpoint /api/info/me)                           modules/endpoint
```

Where things live:

| Path | What |
|------|------|
| `modules/parent` | Parent pom: Quarkus BOM, versions, plugin configuration (incl. the `core` build setup and the enforcer rule "no -impl dependencies") |
| `modules/tenant-api` | Interfaces: `OrganizationIdHeader`, `TenantDatabase`, `TenantConnectionCatalog`, `RequestTenant` |
| `modules/tenant-impl` | Tenant resolution, tenant catalog (tenant master DB via persistence unit `tenant-master`, `TenantEntity`, `TenantRepository`), tenant DB connections |
| `modules/authentication-api` | Interface `User` |
| `modules/authentication-impl` | `OpencastAuthenticationMechanism`; brings quarkus-security-jpa |
| `modules/database` | `Plant` entity (and future shared entities) |
| `modules/endpoint` | `TestEndpoint` |
| `core/` | Shared source folder compiled into every distribution: `JpaUser` (`@UserDefinition`, implements `User`), central `application.properties` |
| `assemblies/dist-allinone` | Runnable all-in-one distribution |
| `db/`, `compose.yaml` | Local PostgreSQL databases (tenant master + tenantA–C) |

Module rules: -api modules contain only interfaces; modules never depend on other modules' -impl
modules; only `assemblies/dist-*` depend on -impl modules (enforced by maven-enforcer-plugin).

Persistence units: the default unit (multitenant, one database per tenant) holds the entity
packages listed in `quarkus.hibernate-orm.packages`; the unit `tenant-master` holds only
`TenantEntity`. New entity packages must be added to the package list.

## Open points

- Tenant database passwords are stored in plain text in the tenant table for now.
- Connection pools of a tenant are never replaced or closed while the application runs: changed
  credentials need a restart; a disabled tenant is rejected but its pool stays open.
- Programmatically created pools are not covered by Quarkus datasource health checks or metrics.
- The tenant catalog must stay non-blocking (in-memory); a slower catalog needs a cache.
- Roles come from the `roles` column, but nothing checks them yet (no `@RolesAllowed` endpoints).
- IntelliJ will complain about `core/` being a source folder of several modules once a second
  `dist-*` exists.
- Not verified yet: `mvn quarkus:dev` picking up changes in `core/`; native builds; the application
  running against the compose databases (only the databases themselves were checked), including
  the schema validation of the `tenant-master` persistence unit.
- `assemblies/dist-allinone` has no end-to-end tests at the moment, so no test starts the
  application with the configuration from `core/`.
