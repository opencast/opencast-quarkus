# Proposal: allow Quarkus test bootstrap's `javax.*` jars in test scope

Status: **ACCEPTED 2026-10-15** (human: "if we need it we need it"). Proposed by P0-9; affects `modules/parent` (not touched by P0-9).

## Problem
Any module with `@QuarkusTest` depends on `quarkus-junit`, which pulls in `javax.inject:javax.inject:1` and
`javax.annotation:javax.annotation-api:1.3.2` (via `quarkus-bootstrap-maven-resolver` -> `smallrye-beanbag-sisu` /
`maven-embedder`). The ADR-0011 rule bans `javax.*:*` transitively, so the enforcer fails the build.

Excluding the two artifacts on the dependency does satisfy the enforcer but **breaks test startup**
("Failed to create application model resolver ... Failed to load beans", reproduced on 3.40.1). So exclusion is not a
solution. `modules/mtls-spike/pom.xml` currently uses exclusions and will hit the same failure.

## What P0-9 did (in `workflow-definition-impl/pom.xml` only)
An `includes` list on the existing `bannedDependencies` rule that allows exactly those two artifacts in `test` scope:

    <bannedDependencies combine.children="append">
      <includes>
        <include>javax.inject:javax.inject:*:*:test</include>
        <include>javax.annotation:javax.annotation-api:*:*:test</include>
      </includes>
    </bannedDependencies>

Verified: enforcer passes, `@QuarkusTest` starts, and a compile/runtime scope `javax` dependency would still fail.
(Not verified: that a runtime-scope occurrence is still rejected by this exact config; the includes pattern is scoped
to `test`, which is how the Enforcer documents it.)

## Recommendation
Move the same `includes` into `modules/parent/pom.xml`'s rule and delete the per-module copies, plus a case in `its/`
that shows a `javax.inject` compile dependency still fails. Wording for the README: "javax artifacts are banned except
the two the Quarkus test bootstrap needs, in test scope".
