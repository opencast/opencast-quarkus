# message-broker-api

Port of `opencast/modules/message-broker-api` (ADR-0007: the three update handler interfaces and the item types stay
unchanged; producers inject `@All List<...Handler>`). Only the jakarta rename was applied, and the
`@ParametersAreNonnullByDefault` annotation (jsr305, a banned `javax.annotation` package) was removed from
`AssetManagerItem`; it is a static-analysis hint without runtime effect.

**Not in the reactor yet.** It depends on `opencast-dublincore` and `opencast-workspace-api`, which are not ported. Add
`<module>modules/message-broker-api</module>` to the root pom after them.
Verified so far: the sources compile (Java 21) against `common` and sed-converted copies of the reference sources of
`dublincore`, `metadata-api`, `list-providers-api` and `workspace-api` in a scratch directory. The module has no tests.
Note for the `dublincore` port: it uses `javax.annotation.Nonnull` (jsr305), which the banned-API check rejects.
