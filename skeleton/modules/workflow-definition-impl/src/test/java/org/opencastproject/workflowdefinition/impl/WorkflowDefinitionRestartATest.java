package org.opencastproject.workflowdefinition.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.opencastproject.workflowdefinition.WorkflowDefinitionService;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;

/** Application start with version 1 of a workflow file. See {@link WorkflowDefinitionRestartBTest}. */
@QuarkusTest
@WithTestResource(value = WorkflowDefinitionRestartATest.Content.class)
class WorkflowDefinitionRestartATest {

  public static class Content extends WorkflowContentSupport.PrepareContent {
    @Override
    String root() {
      return "restart-content";
    }

    @Override
    void prepare(Path workflows) throws IOException {
      WorkflowContentSupport.copyFixture("simple.yaml", workflows.resolve("simple.yaml"));
    }
  }

  @Inject
  WorkflowDefinitionService service;

  @Test
  void startsWithVersionOne() {
    assertEquals("Simple", service.get("simple", null).orElseThrow().getTitle());
  }
}
