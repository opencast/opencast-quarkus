package org.opencastproject.workflowdefinition.impl;

import org.opencastproject.content.ContentChange;
import org.opencastproject.content.ContentEntry;
import org.opencastproject.content.ContentSources;
import org.opencastproject.workflow.api.WorkflowDefinition;
import org.opencastproject.workflow.api.WorkflowIdentifier;
import org.opencastproject.workflow.api.YamlWorkflowParser;
import org.opencastproject.workflowdefinition.WorkflowDefinitionService;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import org.jboss.logging.Logger;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Replaces the {@code WorkflowDefinitionScanner} (a Felix FileInstall {@code ArtifactInstaller}): the same
 * install / update / uninstall bookkeeping, driven by {@link ContentChange} events. Definitions are exposed, not run.
 */
@ApplicationScoped
public class WorkflowDefinitionServiceImpl implements WorkflowDefinitionService {

  private static final Logger logger = Logger.getLogger(WorkflowDefinitionServiceImpl.class);

  @Inject
  ContentSources contentSources;

  @Inject
  WorkflowDefinitionConfig config;

  /** Installed definitions by identifier; guarded by {@code this}. */
  private final Map<WorkflowIdentifier, WorkflowDefinition> installed = new HashMap<>();
  /** Content id (file) to the identifier installed from it. */
  private final Map<String, WorkflowIdentifier> byFile = new HashMap<>();
  private final Map<String, String> failures = new TreeMap<>();

  void onChange(@Observes ContentChange change) {
    if (!CONTENT_TYPE.equals(change.type())) {
      return;
    }
    synchronized (this) {
      switch (change.kind()) {
        case REMOVED -> uninstall(change.id());
        case ADDED, CHANGED -> {
          uninstallKeepingFailure(change.id());
          install(change.id());
        }
      }
    }
  }

  private void install(String file) {
    try {
      ContentEntry entry = contentSources.require(CONTENT_TYPE).get(file)
          .orElseThrow(() -> new IllegalStateException("file vanished"));
      WorkflowDefinition definition;
      try (InputStream in = entry.open()) {
        definition = YamlWorkflowParser.parseWorkflowDefinition(in);
      }
      if (definition.getOperations().isEmpty()) {
        if (config.requireOperations()) {
          throw new IllegalArgumentException("no operations");
        }
        logger.warnf("Workflow '%s' has no operations", definition.getId());
      }
      WorkflowIdentifier id = new WorkflowIdentifier(definition.getId(), definition.getOrganization());
      for (var other : byFile.entrySet()) {
        if (other.getValue().equals(id)) {
          throw new IllegalArgumentException("identifier already registered by file " + other.getKey());
        }
      }
      installed.put(id, definition);
      byFile.put(file, id);
      failures.remove(file);
      logger.infof("Workflow definition '%s' from '%s' installed", id, file);
    } catch (Exception e) {
      failures.put(file, e.getMessage());
      logger.warnf("Unable to install workflow from '%s': %s", file, e.getMessage());
    }
  }

  private void uninstall(String file) {
    uninstallKeepingFailure(file);
    failures.remove(file);
  }

  private void uninstallKeepingFailure(String file) {
    WorkflowIdentifier id = byFile.remove(file);
    if (id != null) {
      installed.remove(id);
      logger.infof("Workflow definition '%s' from '%s' uninstalled", id, file);
    }
  }

  @Override
  public synchronized Optional<WorkflowDefinition> get(String id, String organization) {
    WorkflowDefinition exact = installed.get(new WorkflowIdentifier(id, organization));
    return Optional.ofNullable(exact != null ? exact : installed.get(new WorkflowIdentifier(id, null)));
  }

  @Override
  public synchronized List<WorkflowDefinition> list(String organization) {
    Map<String, WorkflowDefinition> byId = new HashMap<>();
    installed.values().stream().filter(d -> d.getOrganization() == null).forEach(d -> byId.put(d.getId(), d));
    if (organization != null) {
      installed.values().stream().filter(d -> organization.equals(d.getOrganization()))
          .forEach(d -> byId.put(d.getId(), d));
    }
    List<WorkflowDefinition> result = new ArrayList<>(byId.values());
    result.sort(Comparator
        .comparing(WorkflowDefinition::getTitle, Comparator.nullsFirst(String.CASE_INSENSITIVE_ORDER))
        .thenComparing(WorkflowDefinition::getId));
    return result;
  }

  @Override
  public synchronized Map<String, String> failures() {
    return new TreeMap<>(failures);
  }
}
