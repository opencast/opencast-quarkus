# 04 – Local databases: compose.yaml, SQL scripts, PostgreSQL 18

## Setup

`compose.yaml` in the project root starts four PostgreSQL databases:

| Service | Port | Database | User / password |
|---|---|---|---|
| tenant-master | 5432 | tenantMaster | tenantMaster / tenantMaster |
| tenant-a | 5433 | tenantA | tenantA / tenantA |
| tenant-b | 5434 | tenantB | tenantB / tenantB |
| tenant-c | 5435 | tenantC | tenantC / tenantC |

SQL scripts in `db/` run when a database is created for the first time:

- `db/tenant-master/01-schema.sql`: `tenant` table (id = `Organization-Id`, jdbc_url, username,
  password, enabled, pool sizes, created_at) with check constraints.
- `db/tenant-master/02-tenants.sql`: tenantA–C, pointing at `localhost:5433–5435`, i.e. for an
  application running on the host.
- `db/tenant/01-schema.sql`: shared schema of every tenant database (`users`, `plant`).
- `db/tenantA|B|C/02-data.sql`: 2 users and 5 plants per tenant, all different.


## Verification done

With PostgreSQL 18.7 via podman-compose: all four databases healthy, password login works for each,
tenant table and data correct, check constraints reject `__bootstrap`, ids with spaces, ids longer
than 64 characters and invalid pool sizes. The bcrypt hashes were cross-checked with PostgreSQL's
own `crypt()` (pgcrypto, inside a rolled-back transaction).

Not verified: the application itself running against these databases.
