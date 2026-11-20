# 09 – Tenant master as a Hibernate entity: own persistence unit, Jakarta Data `@Find`

## Request

`DatabaseTenantConnectionCatalog` read the `tenant` table with plain JDBC and an SQL string. Goal:
no SQL in the code; the tenant master table should be a Hibernate entity.

## Query language in Java code – what is common practice?

Researched before deciding:

- **JPQL/HQL** is the standard for static queries; it works on entities and attributes, not tables
  and columns.
- **Criteria API** is meant for queries built at runtime (optional filters); verbose for fixed
  queries.
- **Native SQL** only where JPQL cannot express the query or database-specific features are needed.
- In any case: bound parameters instead of string concatenation; queries in one place
  (repository).
- Newer: **Jakarta Data repositories** (Hibernate Data Repositories). A method annotated with
  `@Find` needs no query string; Hibernate's annotation processor generates the implementation
  and checks it against the entity at compile time.

Chosen: Jakarta Data with `@Find`.

## Why a separate persistence unit

The default persistence unit runs with `multitenant=DATABASE`: every query goes to the database of
the current request's tenant. The tenant catalog must always read the master database, also at
startup and from the scheduler, where there is no request. A second, non-multitenant persistence
unit `tenant-master` on the existing `tenant-master` datasource does exactly that. Several
persistence units may share one datasource.

`OrmTenantResolver` and `ProgrammaticTenantConnectionResolver` are annotated with
`@PersistenceUnitExtension` without a name, so they only apply to the default unit; database per
tenant keeps working unchanged. `multitenant=DATABASE` is also a per-unit setting; the new unit has
the default `NONE`.

## Implementation (modules/tenant-impl, package `…tenant.master`)

| Class | Role |
|---|---|
| `TenantEntity` | Entity for the `tenant` table (id, jdbc_url, username, password, enabled, pool sizes) |
| `TenantRepository` | `@Repository(dataStore = "tenant-master")` with `@Find List<TenantEntity> findByEnabled(boolean enabled)` |
| `TenantRepository_` | Generated at compile time (`@Dependent` bean, uses a `StatelessSession` of the `tenant-master` unit) |
| `TenantMaster` | Constants for the datasource and persistence unit name |

- `DatabaseTenantConnectionCatalog` calls the repository inside `QuarkusTransaction.requiringNew()`
  and converts the rows to `TenantDatabaseEntry` (which still validates the connection data). The
  behaviour is unchanged: in-memory, reloaded every 10s, invalid rows skipped with a warning.
- `pom.xml` of tenant-impl: dependency `jakarta.data:jakarta.data-api`, annotation processor
  `org.hibernate.orm:hibernate-processor` (versions from the Quarkus BOM via
  `annotationProcessorPathsUseDepMgmt`).
- Configuration (core and tenant-impl test config):

```properties
quarkus.hibernate-orm.packages=org.opencast.quarkus.security.core,org.opencast.quarkus.security.database
quarkus.hibernate-orm."tenant-master".datasource=tenant-master
quarkus.hibernate-orm."tenant-master".packages=org.opencast.quarkus.security.tenant.master
quarkus.hibernate-orm."tenant-master".schema-management.strategy=validate
```

  The new unit validates the entity against the table at startup.

## Findings

- **Entity packages are mandatory for the default unit as soon as a second unit exists**
  (build error "Packages must be configured for the default persistence unit"). Every new entity
  package must be added to `quarkus.hibernate-orm.packages`, otherwise it belongs to no unit.
- Package settings include subpackages. The tenant-impl test entity `TenantRecord` was therefore
  moved from `…tenant` to `…tenant.testdata`; otherwise the default unit would also have included
  `…tenant.master`.
- **No `@Immutable` on `TenantEntity`:** with the `StatelessSession` of the generated repository,
  Hibernate 7.4.9 fails while reading ("session is not an EventSource"). The entity is read-only by
  convention (the repository has no write methods).

## Verification

Full build with all tests green (tenant-impl 20, database 4, dist-allinone 2). The tests use H2;
starting the application against the PostgreSQL databases (where the new unit validates the real
`tenant` table) has not been done yet.
