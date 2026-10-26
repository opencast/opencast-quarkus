package org.opencastproject.build.enforcer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.enforcer.rule.api.AbstractEnforcerRule;
import org.apache.maven.enforcer.rule.api.EnforcerRuleException;
import org.apache.maven.model.Dependency;
import org.apache.maven.project.MavenProject;

import javax.inject.Inject;
import javax.inject.Named;

/**
 * Enforces the structure rules of ADR-0002.
 *
 * <p>Naming convention: a service {@code X} consists of the artifacts {@code X-api}, {@code X-impl} and
 * {@code X-remote} (in the project's group).</p>
 * <ul>
 *   <li>A subproject that is not a distribution (packaging other than {@code quarkus}) must not depend on an
 *       {@code -impl} or {@code -remote} artifact (test scope excepted).</li>
 *   <li>A distribution must contain, for every {@code X-api} it ends up with, exactly one of {@code X-impl} and
 *       {@code X-remote}.</li>
 * </ul>
 *
 * <p>Parameter {@code apiOnly}: comma separated service names (e.g. {@code opencast-workflow-service}) that may be
 * present without an implementation in a distribution. Meant for APIs that arrive as a transitive dependency of
 * another subproject while their implementation is not ported yet; remove the entry when it is.</p>
 */
@Named("oneImplementationPerApi")
public class OneImplementationPerApi extends AbstractEnforcerRule {

  private static final String API = "-api";
  private static final String IMPL = "-impl";
  private static final String REMOTE = "-remote";
  private static final String DISTRIBUTION_PACKAGING = "quarkus";

  @Inject
  private MavenProject project;

  /** Comma separated services that may lack an implementation, see class comment. Set from the enforcer configuration. */
  private String apiOnly = "";

  public void setApiOnly(String apiOnly) {
    this.apiOnly = apiOnly == null ? "" : apiOnly;
  }

  @Override
  public void execute() throws EnforcerRuleException {
    List<String> problems = new ArrayList<>();
    if (DISTRIBUTION_PACKAGING.equals(project.getPackaging())) {
      checkDistribution(project, problems, apiOnly);
    } else {
      checkRegularSubproject(project, problems);
    }
    if (!problems.isEmpty()) {
      throw new EnforcerRuleException("ADR-0002 violated in " + project.getArtifactId() + ":\n  - "
          + String.join("\n  - ", problems));
    }
  }

  private static void checkRegularSubproject(MavenProject project, List<String> problems) {
    for (Dependency dependency : project.getDependencies()) {
      if (!project.getGroupId().equals(dependency.getGroupId()) || Artifact.SCOPE_TEST.equals(dependency.getScope())) {
        continue;
      }
      String artifactId = dependency.getArtifactId();
      if (artifactId.endsWith(IMPL) || artifactId.endsWith(REMOTE)) {
        problems.add("depends on " + artifactId + "; only distributions may depend on -impl or -remote artifacts, "
            + "other subprojects must depend on the -api artifact");
      }
    }
  }

  private static void checkDistribution(MavenProject project, List<String> problems, String apiOnly) {
    Set<String> exempt = new TreeSet<>();
    for (String name : apiOnly.split("[,\\s]+")) {
      if (!name.isEmpty()) {
        exempt.add(name);
      }
    }
    Map<String, Set<String>> kindsByService = new TreeMap<>();
    for (Artifact artifact : project.getArtifacts()) {
      if (!project.getGroupId().equals(artifact.getGroupId()) || Artifact.SCOPE_TEST.equals(artifact.getScope())) {
        continue;
      }
      String artifactId = artifact.getArtifactId();
      for (String suffix : new String[] {API, IMPL, REMOTE}) {
        if (artifactId.endsWith(suffix)) {
          String service = artifactId.substring(0, artifactId.length() - suffix.length());
          kindsByService.computeIfAbsent(service, k -> new TreeSet<>()).add(suffix);
        }
      }
    }
    kindsByService.forEach((service, kinds) -> {
      if (kinds.contains(IMPL) && kinds.contains(REMOTE)) {
        problems.add("contains both " + service + IMPL + " and " + service + REMOTE
            + "; exactly one implementation per API is allowed");
      } else if (kinds.contains(API) && !exempt.contains(service) && !kinds.contains(IMPL) && !kinds.contains(REMOTE)) {
        problems.add("contains " + service + API + " but neither " + service + IMPL + " nor " + service + REMOTE);
      }
    });
  }
}
