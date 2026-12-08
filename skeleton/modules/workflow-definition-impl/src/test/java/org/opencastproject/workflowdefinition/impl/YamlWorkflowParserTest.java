package org.opencastproject.workflowdefinition.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.workflow.api.RetryStrategy;
import org.opencastproject.workflow.api.WorkflowDefinition;
import org.opencastproject.workflow.api.WorkflowInstance.WorkflowState;
import org.opencastproject.workflow.api.WorkflowOperationDefinition;
import org.opencastproject.workflow.api.WorkflowParsingException;
import org.opencastproject.workflow.api.WorkflowStateMapping;
import org.opencastproject.workflow.api.YamlWorkflowParser;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

class YamlWorkflowParserTest {

  private static WorkflowDefinition fixture(String name) throws IOException, WorkflowParsingException {
    try (InputStream in = YamlWorkflowParserTest.class.getResourceAsStream("/fixtures/" + name)) {
      return YamlWorkflowParser.parseWorkflowDefinition(in);
    }
  }

  @Test
  void readsAllFieldsAndDefaults() throws IOException, WorkflowParsingException {
    WorkflowDefinition wf = fixture("simple.yaml");
    assertEquals("simple", wf.getId());
    assertEquals("Simple", wf.getTitle());
    assertEquals("Two operations.", wf.getDescription());
    assertNull(wf.getOrganization());
    assertEquals(5, wf.getDisplayOrder());
    assertEquals(List.of("archive"), List.of(wf.getTags()));
    assertEquals(List.of("ROLE_X"), List.copyOf(wf.getRoles()));
    assertEquals(1, wf.getStateMappings().size());
    WorkflowStateMapping mapping = wf.getStateMappings().iterator().next();
    assertEquals(WorkflowState.RUNNING, mapping.getState());
    assertEquals("LABEL.RUNNING", mapping.getValue());

    WorkflowOperationDefinition first = wf.getOperations().get(0);
    assertEquals("first", first.getId());
    assertTrue(first.isFailWorkflowOnException());
    assertEquals(1, first.getMaxAttempts());
    assertEquals(RetryStrategy.NONE, first.getRetryStrategy());
    assertEquals("partial-error", first.getExceptionHandlingWorkflow());
    // values are read as text, the first of a duplicated key wins
    assertEquals("true", first.getConfiguration("flag"));
    assertEquals("3", first.getConfiguration("number"));
    assertEquals(Set.of("flag", "number"), first.getConfigurationKeys());

    WorkflowOperationDefinition second = wf.getOperations().get(1);
    assertFalse(second.isFailWorkflowOnException());
    assertEquals("${something}", second.getExecutionCondition());
    assertEquals("NOT ${other}", second.getSkipCondition());
    assertEquals(3, second.getMaxAttempts());
    assertEquals(RetryStrategy.HOLD, second.getRetryStrategy());
  }

  @Test
  void rejectsUnknownKeys() {
    assertThrows(WorkflowParsingException.class, () -> fixture("broken.yaml"));
  }

  /**
   * Corpus: every workflow shipped with Opencast must still parse. The files are a verbatim copy of {@code etc/workflows}
   * of the pinned old Opencast (reference/versions.env) in src/test/resources/shipped-workflows, so the test needs no
   * checkout and always runs. When the pin changes, copy the folder again.
   */
  @Test
  void shippedWorkflowsParse() throws IOException, WorkflowParsingException {
    Path etc = Path.of("src/test/resources/shipped-workflows").toAbsolutePath().normalize();
    assertTrue(Files.isDirectory(etc), "shipped workflows not found at " + etc);
    try (Stream<Path> files = Files.list(etc)) {
      List<Path> yaml = files.filter(p -> p.toString().endsWith(".yaml")).toList();
      assertFalse(yaml.isEmpty());
      Set<String> ids = new java.util.HashSet<>();
      for (Path file : yaml) {
        try (InputStream in = Files.newInputStream(file)) {
          WorkflowDefinition wf = YamlWorkflowParser.parseWorkflowDefinition(in);
          assertTrue(ids.add(wf.getId()), "duplicate id in " + file);
          assertFalse(wf.getOperations().isEmpty(), file.toString());
        }
      }
    }
  }
}
