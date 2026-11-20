# 01 – Tenant resolution from the `Organization-Id` header

## Request

Implement tenant resolution in `modules/tenant` with the existing
[quarkus-multitenancy](https://github.com/quarkiverse/quarkus-multitenancy) extension. The tenant
comes from the HTTP header `Organization-Id`.

## What the extension offers

- `quarkus-multitenancy-http`: a JAX-RS filter (`TenantFilter`) runs a chain of `TenantResolver`s
  and stores the result in the request-scoped `TenantContext`.
- Built-in strategies `header`, `cookie`, `jwt`, `path`; custom `TenantResolver` beans run first.
- Resolver outcomes: `Resolved`, `NotApplicable` (try the next one), `Rejected` (HTTP 401).
- If nothing resolves, the configured default tenant (`public`) is used.
- Resolved ids are validated (pattern, max. length) and rejected with HTTP 400 if invalid.

## First implementation

- Built-in `header` strategy with `header-name=Organization-Id`; cookie strategy switched off.
- A custom guard resolver made the header mandatory: without it the extension would silently put
  the request into the default tenant `public`.
- Tenant ids limited to `[A-Za-z0-9_-]+`, max. 64 characters.

## Later changes (see the other files)

- quarkus-multitenancy upgraded from 0.2.0 to 0.3.0, which added `strategy=none`.
- The guard became `OrganizationResolver`, which now does the whole header resolution itself,
  because it must also work before authentication on the Vert.x layer, where the extension's
  built-in strategies cannot run (they need the JAX-RS `ContainerRequestContext`).
- It checks the id format first, then whether the tenant exists in the tenant catalog. Missing,
  invalid, unknown or disabled tenants are all rejected with 401.
- The ORM module's legacy `X-Tenant` header filter is switched off so `Organization-Id` is the only
  way to select a tenant.

## Things to know

- The header was first called `ORGANIZATION_ID`. Header names with underscores are dropped by some
  proxies by default (nginx needs `underscores_in_headers on;`), so it was renamed to
  `Organization-Id` (see 08).
- `__bootstrap` is a reserved tenant id since quarkus-multitenancy 0.2: it can never be selected by
  a request and must not be the default tenant.
