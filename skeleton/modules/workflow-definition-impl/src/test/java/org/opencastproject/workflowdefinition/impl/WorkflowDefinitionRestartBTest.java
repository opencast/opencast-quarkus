package org.opencastproject.workflowdefinition.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.opencastproject.workflowdefinition.WorkflowDefinitionService;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;

/**
 * A changed workflow file is visible after a restart: this class has its own test resource, so Quarkus starts a new
 * application for it, over the same directory as {@link WorkflowDefinitionRestartATest}. The resource replaces the
 * file with version 2 before that application starts, whichever test class runs first.
 */
@QuarkusTest
@WithTestResource(value = WorkflowDefinitionRestartBTest.Content.class)
class WorkflowDefinitionRestartBTest {

  public static class Content extends WorkflowContentSupport.PrepareContent {
    @Override
    String root() {
      return "restart-content";
    }

    @Override
    void prepare(Path workflows) throws IOException {
      WorkflowContentSupport.copyFixture("simple-v2.yaml", workflows.resolve("simple.yaml"));
    }
  }

  @Inject
  WorkflowDefinitionService service;

  @Test
  void startsWithVersionTwo() {
    assertEquals("Simple, edited", service.get("simple", null).orElseThrow().getTitle());
  }
}
