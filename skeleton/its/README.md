# Build rule tests

Deliberately broken example projects that prove the build rules work. They are not part of the normal build; run
them with

```bash
./mvnw -Pits verify
```

`projects/` holds one project per rule violation. Each has an `invoker.properties` stating whether the build must
fail or succeed; the Maven Invoker plugin runs them and fails the outer build if the result differs.

| Project | Rule | Expected |
|---|---|---|
| `banned-dependencies` | ADR-0011 banned list; run 1 is a control without a banned dependency, every further run adds one | run 1 passes, all others fail |
| `both-impl-and-remote` | a distribution contains `X-impl` and `X-remote` (ADR-0002) | fails |
| `no-implementation` | a distribution contains `X-api` but no implementation | fails |
| `module-depends-on-impl` | a regular subproject depends on an `-impl` artifact | fails |
| `valid-distribution` | control: api + impl + consumer in a distribution | passes |
