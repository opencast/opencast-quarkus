package org.opencastproject.workflowdefinition.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.content.ContentChange;
import org.opencastproject.content.ContentSources;
import org.opencastproject.workflow.api.WorkflowDefinition;
import org.opencastproject.workflowdefinition.WorkflowDefinitionService;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;

import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * The event path with the watcher switched off (the default): content changes reach the service through
 * {@link ContentChange} events, triggered here by an explicit refresh and by firing an event directly.
 */
@QuarkusTest
@WithTestResource(value = WorkflowDefinitionEventPathTest.Content.class)
class WorkflowDefinitionEventPathTest {

  public static class Content extends WorkflowContentSupport.PrepareContent {
    @Override
    String root() {
      return "event-path-content";
    }

    @Override
    void prepare(Path workflows) throws IOException {
      WorkflowContentSupport.copyFixture("simple.yaml", workflows.resolve("simple.yaml"));
    }
  }

  @Inject
  WorkflowDefinitionService service;

  @Inject
  ContentSources sources;

  @Inject
  Event<ContentChange> events;

  Path dir() {
    return Path.of("target", "event-path-content", "workflows").toAbsolutePath();
  }

  @Test
  void addChangeRemoveReachTheService() throws IOException {
    // loaded at startup through the same events
    assertEquals("Simple", service.get("simple", null).orElseThrow().getTitle());
    assertEquals(2, service.get("simple", null).orElseThrow().getOperations().size());

    // added
    WorkflowContentSupport.copyFixture("other.yaml", dir().resolve("other.yaml"));
    assertEquals(1, sources.refresh("workflows"));
    assertEquals(List.of("another one", "Simple"), titles());

    // changed (different file content for an installed file)
    WorkflowContentSupport.copyFixture("simple-v2.yaml", dir().resolve("simple.yaml"));
    Files.setLastModifiedTime(dir().resolve("simple.yaml"),
        java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 5000));
    assertEquals(1, sources.refresh("workflows"));
    WorkflowDefinition changed = service.get("simple", null).orElseThrow();
    assertEquals("Simple, edited", changed.getTitle());
    assertEquals(1, changed.getOperations().size());

    // a second file with an existing id is refused and reported, the first stays
    WorkflowContentSupport.copyFixture("duplicate.yaml", dir().resolve("duplicate.yaml"));
    sources.refresh("workflows");
    assertEquals("another one", service.get("other", null).orElseThrow().getTitle());
    assertTrue(service.failures().containsKey("duplicate.yaml"));

    // an invalid file is reported, nothing else is affected
    WorkflowContentSupport.copyFixture("broken.yaml", dir().resolve("broken.yaml"));
    sources.refresh("workflows");
    assertTrue(service.failures().containsKey("broken.yaml"));
    assertTrue(service.get("broken", null).isEmpty());

    // removed
    Files.delete(dir().resolve("other.yaml"));
    Files.delete(dir().resolve("duplicate.yaml"));
    Files.delete(dir().resolve("broken.yaml"));
    sources.refresh("workflows");
    assertTrue(service.get("other", null).isEmpty());
    assertTrue(service.failures().isEmpty());
    assertEquals(List.of("Simple, edited"), titles());
  }

  @Test
  void eventsOfOtherTypesAreIgnored() {
    events.fire(new ContentChange("encoding", "x.properties", ContentChange.Kind.ADDED));
    assertTrue(service.failures().isEmpty());
  }

  private List<String> titles() {
    return service.list(null).stream().map(WorkflowDefinition::getTitle).toList();
  }
}
