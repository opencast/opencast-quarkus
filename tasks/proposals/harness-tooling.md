# Proposal: tooling dependencies of the harness (P0-5)

Status: **proposal, needs a human decision.** Nothing here touches the Quarkus build or any shipped artifact.

## What was added, and what it depends on
| Item | Dependency | Used by | Notes |
|---|---|---|---|
| `harness/oc-harness` (runner, normalisers, diff, L1 comparator) | Python ≥ 3.9 standard library only | developers / CI | No pip packages. Same stance as `tools/*.py`. |
| Generated media fixtures | `ffmpeg` on the host | scenarios with `ffmpeg-testsrc` fixtures | Already required by `reference/scripts/smoke.sh`. |
| `reference/scripts/jacoco-report.sh` | **JaCoCo CLI** `org.jacoco:org.jacoco.cli:0.8.12:nodeps` (EPL-2.0), downloaded from Maven Central into `reference/work/jacoco/` | coverage report of the reference | Same version and origin as the agent that P0-1 already downloads (`JACOCO_VERSION`). Dev tool only, never packaged. |
| Same script | Docker, to read the class files out of the reference image | | Already required for the reference. |

## Decisions asked for
1. **Accept the JaCoCo CLI as a downloaded dev tool** (like the agent). Alternative: use the JaCoCo Maven plugin
   (`jacoco:report`) from a throw-away POM, which needs the opencast class files laid out as a Maven project: more work,
   no benefit.
2. **Python for the harness** (alternative: Java 21 with Jackson/SnakeYAML added as test-scope dependencies, which are in the
   Quarkus BOM but would make the harness a Maven module that needs the skeleton). Recommendation: Python for the runner and
   comparator now; Java only for the L1 recorder / replay glue (it reads and writes the plain JSON golden format with the
   JSON library of the module under test). Revisit if the harness should run inside the Maven build of the new project.
3. **Pin the JaCoCo CLI jar by checksum** once accepted (the agent is not pinned either, see reference/README.md).
