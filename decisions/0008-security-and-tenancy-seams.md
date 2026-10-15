# ADR-0008: Security and tenancy seams

Status: **Accepted** (stub now, rewrite later); details **proposed**

## Context
Authentication is out of scope for the prototype because it will be rewritten later:
- users: **OIDC** (external identity providers handle LDAP, Shibboleth, CAS, …)
- API clients: **Basic**
- ingest / capture agents: **Digest** (prototype in `digest/`)

Multi-tenancy is out of scope; later: database per tenant (ADR-0005).

The interfaces are used everywhere. They live mostly in `common` (`org.opencastproject.security.api`: `SecurityService`,
`Organization`, `User`, `OrganizationDirectoryService`, `UserDirectoryService`, `AuthorizationService`,
`TrustedHttpClient`, …; a `DefaultOrganization` already exists).

## Decision
1. **Keep the interfaces; stub the implementations.** A stub module provides: one default organisation (stable ID
   and name, taken from `DefaultOrganization`), one fixed administrative user, and an `AuthorizationService` that
   permits everything. Ported code compiles and behaves unchanged against it.
2. **No authentication in the prototype** on any endpoint. This applies to the new system only; the harness
   authenticates against the reference and strips credentials from comparisons.
3. **Extract, don't enforce, the access rules now.** The ~300 `intercept-url` rules and their roles in
   `etc/security/mh_default_org.xml` are converted by an agent into a machine-readable
   `contract/access-matrix.yaml` (path pattern, method, roles). It is not enforced in the prototype but is the input
   for the later Quarkus security policy.
4. Modules of the auth / identity layer are marked `defer` in the ledger (security-*, userdirectory-ldap and the LMS
   user-directory modules) and are not ported now. `userdirectory` (core) is treated as part of the seam.
5. The inter-node channel is protected by mTLS from the start (ADR-0006); that is separate from user authentication.
6. Nothing is built that makes a later `HttpAuthenticationMechanism` / identity provider hard to add: no code reads
   credentials itself, and `TrustedHttpClient` stays an interface with the mTLS implementation behind it.

## Consequences
- Differential tests compare behaviour with the default organisation and admin user on both sides.
- Row-level organisation filtering disappears (ADR-0005); organisation objects still exist in API responses with
  the stable default values, so external clients see what they saw before.
