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

## Accepted 2026-10-15 (proposed by P0-8): IDs, time, schema conventions

Accepted by the human in chat on 2026-10-15 (ID strategy, `Instant` time, Flyway placeholders, no `@Lob`).
Guidance: preserve behaviour where that is easy; where it is not, do not fight for it.
Implemented and tested for the service registry (`skeleton/modules/persistence`, `serviceregistry-impl`) on H2,
PostgreSQL and MariaDB. Quarkus 3.40 ships Hibernate ORM 7.4.

- **ID strategy: one database sequence per entity, `BIGINT`, `allocationSize` 50** (`@GeneratedValue(SEQUENCE)` +
  `@SequenceGenerator`, standard JPA; the Flyway script creates `CREATE SEQUENCE x_seq START WITH 1 INCREMENT BY 50`,
  the increment must equal the allocation size). Why: identity columns disable insert batching and need a round trip
  per row; sequences are portable (H2, PostgreSQL, MariaDB 10.3+), multi-node safe, and keep IDs numeric `long`, so
  IDs exposed through the external contract (job ids, event/series ids are separate, they are UUIDs) keep their shape.
  Consequences: ids are unique but not gap-free and not strictly ordered across nodes (each node pre-allocates a block
  of 50) — never order by id, order by a timestamp (the old queries already do). The old EclipseLink `SEQUENCE` table
  is gone. The migration tool must start each sequence above the old `max(id)`.
- **Time: `java.time.Instant`**, column `TIMESTAMP WITH TIME ZONE` (H2, PostgreSQL) / `TIMESTAMP(6)` (MariaDB). A
  zone-less column broke the dispatcher lease on PostgreSQL when JVM and database time zones differed (the HQL
  `current_timestamp` comparison). `java.util.Date` + `@Temporal` is not used any more.
- **Vendor differences live in Flyway placeholders**, not in vendor script folders: `ts`, `text_medium`, `text_long`
  (values per database in the P0-8 test profiles). Operators must set them per database kind; a distribution
  should provide defaults per kind. Open: whether to switch to vendor script folders if more differences appear.
- **Large text:** no `@Lob`. Plain `String` with a large `length`; columns `TEXT`/`MEDIUMTEXT`/`LONGTEXT`, `CLOB` on H2
  (Hibernate validates H2 columns as CLOB).
- **Schema validation:** tests run `schema-management.strategy=validate` against the Flyway-created schema.
- **Migration script naming:** `db/migration/<module>/V<module number>.<n>__description.sql`, one Flyway location per
  module (`quarkus.flyway.locations` lists them); the service registry is `V10.1`. Version numbers must be unique
  across modules (Flyway orders globally).
- **JPQL / mapping differences found** (EclipseLink -> Hibernate):
  1. `x = CURRENT_TIMESTAMP` in an `UPDATE ... SET` does not type-check against an `Instant` attribute; use the HQL
     `instant` literal.
  2. `@Basic(fetch = LAZY)` is ignored by EclipseLink but honoured by Hibernate (Quarkus enhances entities):
     reading `JpaJob.payload` outside the session failed. Kept eager.
  3. An unannotated `JpaJob parentJob` field was an implicit one-to-one in EclipseLink; it is mapped `@ManyToOne` now
     (and `rootJob`, formerly `@OneToOne`, too: many jobs share a root).
  4. `@Lob String` would map to `oid`/CLOB on PostgreSQL; dropped.
  5. The two named queries that group by organisation (`Job.countByOrganizationAndHost`, `Job.countTypeByOrganization`)
     and the `organization` column are dropped (no organisation column, above).
  6. The old code seeded the `oc_dispatch_lock` row lazily; Flyway seeds it now.
- The second-level cache is unused. `quarkus-hibernate-orm` pulls `javax.cache:cache-api`, which the build rule bans
  but which the extension needs at runtime: see `tasks/proposals/javax-cache.md`.
