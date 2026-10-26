package org.opencastproject.workflowdefinition.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.opencastproject.workflowdefinition.WorkflowDefinition;
import org.opencastproject.workflowdefinition.WorkflowOperationDefinition;
import org.opencastproject.workflowdefinition.WorkflowOperationDefinition.RetryStrategy;
import org.opencastproject.workflowdefinition.WorkflowStateMapping;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

class YamlWorkflowParserTest {

  private static WorkflowDefinition fixture(String name) throws IOException {
    try (InputStream in = YamlWorkflowParserTest.class.getResourceAsStream("/fixtures/" + name)) {
      return YamlWorkflowParser.parse(in);
    }
  }

  @Test
  void readsAllFieldsAndDefaults() throws IOException {
    WorkflowDefinition wf = fixture("simple.yaml");
    assertEquals("simple", wf.id());
    assertEquals("Simple", wf.title());
    assertEquals("Two operations.", wf.description());
    assertNull(wf.organization());
    assertEquals(5, wf.displayOrder());
    assertEquals(List.of("archive"), wf.tags());
    assertEquals(List.of("ROLE_X"), wf.roles());
    assertEquals(List.of(new WorkflowStateMapping(WorkflowStateMapping.State.RUNNING, "LABEL.RUNNING")),
        wf.stateMappings());

    WorkflowOperationDefinition first = wf.operations().get(0);
    assertEquals("first", first.id());
    assertTrue(first.failWorkflowOnException());
    assertEquals(1, first.maxAttempts());
    assertEquals(RetryStrategy.NONE, first.retryStrategy());
    assertEquals("partial-error", first.exceptionHandlingWorkflow());
    // values are read as text, the first of a duplicated key wins, order is kept
    assertEquals(Map.of("flag", "true", "number", "3"), first.configurations());
    assertEquals(List.of("flag", "number"), List.copyOf(first.configurations().keySet()));

    WorkflowOperationDefinition second = wf.operations().get(1);
    assertFalse(second.failWorkflowOnException());
    assertEquals("${something}", second.executeCondition());
    assertEquals("NOT ${other}", second.skipCondition());
    assertEquals(3, second.maxAttempts());
    assertEquals(RetryStrategy.HOLD, second.retryStrategy());
  }

  @Test
  void rejectsUnknownKeys() {
    assertThrows(IOException.class, () -> fixture("broken.yaml"));
  }

  /** Corpus: every workflow shipped with Opencast must still parse. Skipped when the reference checkout is absent. */
  @Test
  void shippedWorkflowsParse() throws IOException {
    Path etc = Path.of("../../../../opencast/etc/workflows").toAbsolutePath().normalize();
    assumeTrue(Files.isDirectory(etc), "reference checkout not found at " + etc);
    try (Stream<Path> files = Files.list(etc)) {
      List<Path> yaml = files.filter(p -> p.toString().endsWith(".yaml")).toList();
      assertFalse(yaml.isEmpty());
      java.util.Set<String> ids = new java.util.HashSet<>();
      for (Path file : yaml) {
        try (InputStream in = Files.newInputStream(file)) {
          WorkflowDefinition wf = YamlWorkflowParser.parse(in);
          assertTrue(ids.add(wf.id()), "duplicate id in " + file);
          assertFalse(wf.operations().isEmpty(), file.toString());
        }
      }
    }
  }
}
