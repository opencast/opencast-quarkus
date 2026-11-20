# 08 – `Organization-Id` header, roles from the database

## Tenant header renamed: `ORGANIZATION_ID` → `Organization-Id`

- `OrganizationIdHeader.NAME`, `quarkus.multi-tenant.http.header-name` (core and tenant-impl test
  config), the SQL comment in `db/tenant-master/01-schema.sql` and the tests (which use the
  constant) all agree. `OrganizationResolver` reads the name from the config.
- The config key is now `opencast.tenant.organization-id.required`, consistent everywhere.
- Advantage: no underscore, so proxies such as nginx no longer drop the header by default. Header
  names are case-insensitive; `organization-id` works too (HTTP/2 always sends lowercase names).

## Roles from the database

Before: roles were fixed to `user` via `@Formula("'user'")`, the table had no roles column.

Now:

- `User.getRoles()` returns `Set<String>`; `JpaUser.roles` is a comma-separated `String` with
  `@Roles` and `@Column(name = "roles", nullable = false, length = 255)`. quarkus-security-jpa splits
  it at commas; `getRoles()` splits and trims it for other modules.
- `db/tenant/01-schema.sql`: column `roles VARCHAR(255) NOT NULL`, directly after `username`.
- Test data: per tenant one admin and one normal user.

| Tenant | `ROLE_ADMIN` | `ROLE_USER` |
|---|---|---|
| tenantA | alice.anderson | adam.adler |
| tenantB | bob.brown | bella.berg |
| tenantC | carla.clark | chris.cole |

Existing local databases must be recreated (`podman compose down -v`, then `up -d`), because the
scripts in `db/` only run on first creation.

## Not verified yet

- Update: the full build with all tests passed after these changes (see 09). The new `roles`
  column is covered by `TenantSchemaTest` (db scripts loaded into H2).
- `assemblies/dist-allinone` currently contains no end-to-end tests.
