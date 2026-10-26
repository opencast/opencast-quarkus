package org.opencastproject.workflowdefinition;

/** Primary key of a definition: id plus optional organization ({@code null}: global). */
public record WorkflowIdentifier(String id, String organization) {

  @Override
  public String toString() {
    return organization == null ? id : organization + "/" + id;
  }
}
