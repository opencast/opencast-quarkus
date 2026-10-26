package org.opencastproject.workflow.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.mediapackage.MediaPackage;
import org.opencastproject.mediapackage.MediaPackageBuilderFactory;
import org.opencastproject.workflow.api.WorkflowInstance.WorkflowState;
import org.opencastproject.workflow.api.WorkflowOperationInstance.OperationState;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Date;
import java.util.Map;

/** The wire formats of the workflow types (XML via JAXB, YAML via Jackson) and the in-memory instance logic. */
class WorkflowSerializationTest {

  private static final String YAML = """
      id: demo
      title: Demo
      tags: [archive]
      operations:
        - id: first
          fail-on-error: false
          max-attempts: 3
          retry-strategy: retry
          configurations:
            - key: value
        - id: second
      """;

  @Test
  void definitionRoundTripsFromYamlThroughXml() throws Exception {
    WorkflowDefinition fromYaml = YamlWorkflowParser.parseWorkflowDefinition(
        new java.io.ByteArrayInputStream(YAML.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    assertEquals("demo", fromYaml.getId());
    assertEquals(RetryStrategy.RETRY, fromYaml.getOperations().get(0).getRetryStrategy());

    WorkflowDefinition fromXml = XmlWorkflowParser.parseWorkflowDefinition(XmlWorkflowParser.toXml(fromYaml));
    assertEquals("Demo", fromXml.getTitle());
    assertEquals(2, fromXml.getOperations().size());
    assertEquals("value", fromXml.getOperations().get(0).getConfiguration("key"));
    assertEquals(3, fromXml.getOperations().get(0).getMaxAttempts());
    assertTrue(fromXml.containsTag("archive"));
  }

  @Test
  void instanceRoundTripsThroughXml() throws Exception {
    MediaPackage mp = MediaPackageBuilderFactory.newInstance().newMediaPackageBuilder().createNew();
    WorkflowDefinition def = YamlWorkflowParser.parseWorkflowDefinition(
        new java.io.ByteArrayInputStream(YAML.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    WorkflowInstance instance = new WorkflowInstance(def, mp, null, null, Map.of("k", "v"));
    instance.setId(42);

    WorkflowInstance parsed = XmlWorkflowParser.parseWorkflowInstance(XmlWorkflowParser.toXml(instance));
    assertEquals(42, parsed.getId());
    assertEquals(WorkflowState.INSTANTIATED, parsed.getState());
    assertEquals("demo", parsed.getTemplate());
    assertEquals("v", parsed.getConfiguration("k"));
    assertEquals(mp.getIdentifier().toString(), parsed.getMediaPackage().getIdentifier().toString());
    assertEquals(2, parsed.getOperations().size());
    assertNotNull(parsed.getDateCreated());
    assertNull(parsed.getDateCompleted());
  }

  @Test
  void currentOperationIsTheFirstUnfinishedOne() {
    var ops = new ArrayList<WorkflowOperationInstance>();
    ops.add(new WorkflowOperationInstance("a", OperationState.SUCCEEDED));
    ops.add(new WorkflowOperationInstance("b", OperationState.RETRY));
    ops.add(new WorkflowOperationInstance("c", OperationState.INSTANTIATED));
    var instance = new WorkflowInstance(1, WorkflowState.RUNNING, "t", "t", null, null, null, new Date(), null, null,
        ops, Map.of(), null, null);
    assertEquals("b", instance.getCurrentOperation().getTemplate());
    ops.get(1).setState(OperationState.SKIPPED);
    ops.get(2).setState(OperationState.SKIPPED);
    assertNull(instance.getCurrentOperation());
  }

  @Test
  void retryStrategyRaisesMaxAttempts() {
    WorkflowOperationDefinitionImpl def = new WorkflowOperationDefinitionImpl("x", "d", null, true);
    def.setRetryStrategy(RetryStrategy.HOLD);
    def.setMaxAttempts(1);
    assertEquals(2, new WorkflowOperationInstance(def).getMaxAttempts());
  }
}
