# 03 – Resolving the tenant before authentication

## Problem

The extension resolves the tenant in a JAX-RS filter. Quarkus authenticates requests earlier, on the
Vert.x router, so authentication would run without a tenant. The extension only ships a
`TenantResolutionContext` for JAX-RS (`ContainerRequestContext`).

## Solution

- **`RoutingTenantResolutionContext`** (modules/tenant-impl): a `TenantResolutionContext` wrapping the
  Vert.x `RoutingContext`. Resolvers can ask it for `RoutingContext`, `HttpServerRequest` or the
  headers (`MultiMap`). Asked for `ContainerRequestContext` it returns empty, so the extension's
  built-in resolvers simply report `NotApplicable`.
- **`RoutingContextTenantResolver`**: runs the custom resolver chain with that context, applies the
  extension's rules (validation, default tenant), caches the result on the `RoutingContext`.
- **`PreAuthenticationTenantFilter`**: a Vert.x filter with priority 250. Quarkus registers
  authentication at 200 and authorization at 100 (higher runs first), so it runs before both. It
  rejects requests without a valid tenant (401) before any credentials are checked.
- Paths starting with `/q/` are excluded by default
  (`opencast.tenant.pre-authentication.excluded-paths`), so health/metrics endpoints work without
  the header.

## Finding: `TenantContext` is not available yet

A test showed that the CDI request context is not active while Quarkus authenticates. The
extension's request-scoped `TenantContext` therefore cannot be filled at that stage. The resolved
tenant is published instead

- on the `RoutingContext` (`PreAuthenticationTenantFilter.tenantId(routingContext)` for
  authentication mechanisms, `tenantId(authenticationRequest)` for identity providers), and
- in the request's Vert.x duplicated context (`CurrentRequestTenant`), which follows the request to
  worker threads.

Once the request reaches Quarkus REST, the extension's own filter fills `TenantContext` from the
same header with the same `OrganizationResolver`.

## Hibernate during authentication: `OrmTenantResolver`

quarkus-security-jpa loads users on a worker thread inside a fresh CDI request context, where
`TenantContext` is empty. With the extension's `OrmTenantResolverAdapter` this failed with
`Tenant not set before ORM access`.

`OrmTenantResolver` (modules/tenant-impl) replaces the adapter for the default persistence unit:

1. use `TenantContext` if it holds a tenant,
2. otherwise use `CurrentRequestTenant` (resolved on the Vert.x layer),
3. outside any request (Hibernate startup) use `__bootstrap` (→ tenant master),
4. inside a request without a tenant: fail; if both sources disagree: fail; reserved ids: fail.

## Update (2026-11-18, see 07)

The accessors described above (`PreAuthenticationTenantFilter.tenantId(...)`,
`RoutingContextTenantResolver.tenantId(...)`, `CurrentRequestTenant`) were replaced by the
injectable interface `RequestTenant` in `tenant-api` (`of(RoutingContext)`,
`of(AuthenticationRequest)`, `current()`), implemented by `VertxRequestTenant` in `tenant-impl`.
The module `tenant` is now `tenant-api` + `tenant-impl`.
