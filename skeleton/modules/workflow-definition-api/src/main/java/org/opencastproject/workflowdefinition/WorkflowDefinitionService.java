package org.opencastproject.workflowdefinition;

import org.opencastproject.workflow.api.WorkflowDefinition;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The installed workflow definitions, as {@code workflow-service-api} types (the workflow service reads them from
 * here, see tasks/proposals/workflow-service-mapping.md). Read-only view of the content type {@code workflows}
 * (ADR-0004); the lookup rules are those of the old {@code WorkflowDefinitionScanner}, minus the role check (ADR-0008:
 * the caller applies {@link WorkflowDefinition#getRoles()} once security is back).
 */
public interface WorkflowDefinitionService {

  /** Content type of the definition files, see {@code opencast.content.sources.workflows}. */
  String CONTENT_TYPE = "workflows";

  /**
   * The definition with this id for the organization: the exact match first, then the global definition with that id.
   *
   * @param organization may be {@code null}, which only finds global definitions
   */
  Optional<WorkflowDefinition> get(String id, String organization);

  /**
   * The definitions available to the organization: global ones and those of the organization, the latter winning
   * where ids clash. Sorted by title (case-insensitive, missing title first), as the old natural order, then id.
   */
  List<WorkflowDefinition> list(String organization);

  /** Ids of files that could not be loaded, mapped to the reason. Empty when everything is fine. */
  Map<String, String> failures();
}
