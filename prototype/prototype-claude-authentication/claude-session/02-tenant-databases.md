# 02 – Tenant databases

Hibernate ORM runs with `quarkus.hibernate-orm.multitenant=DATABASE`: every tenant has its own
database. The extension's ORM module passes the tenant id from `TenantContext` to Hibernate.

## Step 1: named Quarkus datasources (replaced)

The first setup had `quarkus.datasource.tenant1`, `tenant2` and `__bootstrap`. Findings when
checking it against quarkus-multitenancy 0.2:

- `__bootstrap` is reserved and only used while Hibernate starts; it is not a "default tenant".
- An unnamed default datasource without URL was configured but unused.
- The ORM module's `X-Tenant` fallback filter was still active.
- `modules/tenant/pom.xml` lacked the Hibernate, JDBC and multitenancy-orm dependencies, so the
  datasource settings were ignored.

A connection resolver mapped tenant id → datasource of the same name and rejected unknown tenants.

## Step 2: programmatic connections (like the extension's demo)

Named datasources are fixed at build time. To add tenants without a rebuild, tenant connections are
created programmatically with Quarkus' `TenantConnectionResolver` SPI:

- `ProgrammaticTenantConnectionResolver` creates an Agroal connection pool (joined to the Narayana
  transaction manager) on a tenant's first use and caches it.
- At first the connection details came from configuration (`ConfiguredTenantConnectionCatalog`).

## Step 3: one central tenant master database (current)

Goal: set up new tenants without a restart. The tenant list moved into a `tenant` table in the
central database `tenantMaster`.

- `TenantConnectionCatalog` reads all enabled rows at startup (startup fails if the master database
  is unreachable) and every `opencast.tenant.catalog.refresh-interval` (default 10s). Reload errors
  are logged; the previous list stays in use.
- Lookups only read the in-memory copy. This matters because tenant resolution runs on the Vert.x
  event loop, which must never block on JDBC.
- Rows with invalid ids, the reserved id `__bootstrap` or broken connection data are skipped with a
  warning. The PostgreSQL table also has checked constraints for the id and pool sizes.
- `tenantMaster` is the only Quarkus datasource (`tenant-master`) and also Hibernate's startup
  database (the reserved `__bootstrap` tenant maps to it).
- `ConfiguredTenantConnectionCatalog` and the config-based tenant list were removed.

Tests use H2 for the tenant master and the tenant databases, including adding and disabling a tenant
at runtime.

## Lifecycle limits

- Hibernate and the resolver keep a tenant's pool once created: changing a tenant's URL or password
  needs a restart; disabling/deleting a tenant rejects its requests but does not close the pool.
- These pools are not covered by Quarkus datasource health checks or metrics.
