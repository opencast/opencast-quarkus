# ADR-0001: Target platform

Status: **Accepted**

## Decision
- Quarkus **3.40 LTS** (supported about 12 months from 2026-09-30), Java 21, JVM mode only.
- Jakarta namespaces throughout; `javax.*` is removed from the code base.
- Versions are managed through the Quarkus BOM. One `quarkus.platform.version` property controls the platform.
- No native images (Batik, JAXB, Saxon and friends make that expensive for little gain).

## Context
Quarkus 4.0 (Beta1 out, final planned end of November 2026) brings Jackson 3, Hibernate ORM 8, Jakarta Persistence 4
and config renames. The team decided to stay on 3.40 for now.

## Consequences / how to keep the move to 4.x cheap
- Only non-deprecated 3.x APIs and config keys; treat startup warnings about unknown or deprecated keys as bugs.
- Plain Jakarta Persistence: no Hibernate-specific APIs, no Panache, no `@GenericGenerator`, no `QueryHints`.
- Keep Jackson usage behind a small utility or the REST layer; no `ObjectMapperCustomizer`.
- Use the TLS registry and the new-style config keys (`.enabled`, `tls`) from the start.
- Optional, non-blocking CI job that builds against the latest Quarkus 4 beta / RC.
- Re-evaluate once 4.0 is final and the Quarkiverse extensions we need (OpenSearch, Amazon S3, …) support it.

See [../dependency-analysis.md](../dependency-analysis.md), part 3.
