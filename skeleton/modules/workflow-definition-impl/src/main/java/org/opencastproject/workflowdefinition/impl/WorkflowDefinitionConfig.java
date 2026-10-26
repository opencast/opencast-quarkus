package org.opencastproject.workflowdefinition.impl;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Settings of the workflow definition service, namespace {@code opencast.workflow-definitions.*} (one mapping per
 * service, see modules/config-conventions.md). Where the definition files are is not configured here but in
 * {@code opencast.content.sources.workflows}.
 */
@ConfigMapping(prefix = "opencast.workflow-definitions")
public interface WorkflowDefinitionConfig {

  /**
   * Reject definitions without operations. The old scanner only logged a warning and installed them, so this is off
   * by default; the shipped {@code noop} workflow has a single operation for the same reason.
   */
  @WithDefault("false")
  boolean requireOperations();
}
