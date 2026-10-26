# security-stub

ADR-0008: the stub implementations of the interfaces in `org.opencastproject.security.api` (module `common`).

| Interface | Stub |
|---|---|
| `SecurityService` | `StubSecurityService`: the default organisation (`DefaultOrganization`, id `mh_default_org`) and one fixed administrative user (`admin`, name `Administrator`, provider `opencast`, roles `ROLE_ADMIN`, `ROLE_SUDO`, `ROLE_USER`, `ROLE_ADMIN_UI`). `setUser` / `setOrganization` / `setUserIP` act per thread and `null` restores the default, so the `SecurityUtil.runAs` pattern works unchanged. |
| `OrganizationDirectoryService` | `StubOrganizationDirectoryService`: exactly one organisation, every URL belongs to it, unknown ids -> `NotFoundException`. Listeners are accepted and never called. |
| `UserDirectoryService`, `RoleDirectoryService` | `StubUserDirectoryService`: the fixed user and its roles; unknown users -> `null` as in the real directory. |
| `AuthorizationService` | `StubAuthorizationService`: `hasPermission` is always true; every media package has the empty ACL with scope `Global`; `setAcl` returns the media package unchanged (attachment `null`), `removeAcl` is the identity. The XACML attachments are not written (the real service, `authorization-xacml`, replaces the bean; see `tasks/proposals/xacml.md`). |

All beans are `@DefaultBean`: a real implementation in the same application replaces them without ambiguity.
Not stubbed: `TrustedHttpClient` (its implementation is the mTLS channel, P0-10), `UserProvider` / `RoleProvider` /
`GroupProvider` (the identity layer is deferred), `StaticFileAuthorization`.

Configuration: `opencast.security.stub.admin-user` (default `admin`).
Distributions must list this subproject; none does yet.
