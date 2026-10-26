package org.opencastproject.workflowdefinition;

import java.util.List;

/**
 * A workflow definition as written in {@code etc/workflows/*.yaml}. Data only; the engine that runs it is not part of
 * this module. Minimal stand-in for the old {@code WorkflowDefinition} until the workflow API is ported.
 *
 * @param organization {@code null} for definitions that apply to every organization
 * @param roles        roles allowed to use the definition; empty means everybody (enforcement is up to the caller)
 */
public record WorkflowDefinition(
    String id,
    String title,
    String description,
    String organization,
    int displayOrder,
    List<String> tags,
    List<String> roles,
    String configurationPanel,
    String configurationPanelJson,
    List<WorkflowOperationDefinition> operations,
    List<WorkflowStateMapping> stateMappings) {

  public WorkflowIdentifier identifier() {
    return new WorkflowIdentifier(id, organization);
  }

  public boolean containsTag(String tag) {
    return tags.contains(tag);
  }
}
