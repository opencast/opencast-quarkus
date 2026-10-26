package org.opencastproject.workflowdefinition.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.content.impl.ContentConfig;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

/**
 * Proves the operator layout proposed in tasks/proposals/config-layout.md: a directory of small property files given
 * by {@code quarkus.config.locations} (one file per module or topic, merged), overridable by environment variables.
 * Here the directory is {@code src/test/resources/conf.d}; the mapped service sees the values without knowing where
 * they came from.
 */
@QuarkusTest
@TestProfile(OperatorConfigLayoutTest.ConfD.class)
class OperatorConfigLayoutTest {

  public static class ConfD implements QuarkusTestProfile {
    @Override
    public Map<String, String> getConfigOverrides() {
      return Map.of("quarkus.config.locations", Path.of("src/test/resources/conf.d").toAbsolutePath().toString());
    }
  }

  @Inject
  WorkflowDefinitionConfig workflows;

  @Inject
  ContentConfig content;

  @Test
  void valuesFromDirectoryAreMerged() {
    assertTrue(workflows.requireOperations());
    assertEquals(Duration.ofSeconds(2), content.watch().debounce());
    // defaults shipped in the jars still apply for everything the directory does not mention
    assertEquals("workflows", content.sources().get("workflows").path().toString());
  }
}
