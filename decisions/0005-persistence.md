# ADR-0005: Persistence

Status: **Accepted** (direction); details **proposed**

## Decision
- **Hibernate ORM** (`quarkus-hibernate-orm`) replaces EclipseLink. Plain Jakarta Persistence only (ADR-0001).
- Connection pooling by Agroal; JDBC drivers for MariaDB, PostgreSQL (and H2 for tests / dev, via Dev Services).
- **Schema is owned by Flyway.** No `ddl-generation` in any profile except throw-away tests. A **new schema** is
  allowed; adopters migrate with a tool (ADR-0010).
- **No organisation column / ID** in the prototype. Multi-tenancy later is **database per tenant**.
- All database access goes through **one session-factory seam** (today: `DBSession` / `DBSessionFactory`), so a tenant
  resolver can later choose the database without touching call sites.
- Start with a single persistence unit covering all entity packages; revisit if modules need independent units.
- Explicit minimum database versions, documented, and `quarkus.datasource.db-version` set explicitly.

## What this changes in the code
- The 25 `persistence.xml` files and 47 entity files lose EclipseLink specifics; the 7 files that import
  `org.eclipse.persistence` need individual attention (asset-manager-impl, common, lifecycle-management-impl,
  serviceregistry).
- Entities drop organisation columns. Code that asks `SecurityService` for the organisation keeps working against the
  stub (ADR-0008), it just no longer filters rows by it.
- Named queries (55 files) are kept as JPQL and verified by differential tests on DB-backed services.

## Decided 2026-10-15: database-per-tenant later, no spike now
From the Quarkus 3.40 Hibernate ORM guide (first ~100k of ~179k characters read): the database strategy is supported
with a `TenantResolver` and one named datasource per tenant; the tenant list is fixed at build time unless connections
are resolved programmatically (`TenantConnectionResolver`), which Opencast will need because organisations are created at
runtime; schema generation is not available in multitenancy mode, so Flyway is required (it can run per tenant); all
tenant databases must share DB kind and version; code outside HTTP requests (Quartz jobs, job dispatcher, event
handlers) needs another way to find the tenant, which a resolver can take from `SecurityService` (ADR-0008).
A spike is deferred until tenancy is picked up; the seam above is the preparation.

## Open / to verify early
- ID generation strategy for the new schema (sequences vs identity) and compatibility of IDs exposed through the
  external contract (the external API exposes identifiers).
- Behaviour differences EclipseLink vs Hibernate for the same JPQL (flush order, lazy loading, date handling). Covered by
  differential tests, tracked per module in the ledger.
