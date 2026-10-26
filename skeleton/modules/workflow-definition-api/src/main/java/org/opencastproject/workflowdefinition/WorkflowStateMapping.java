package org.opencastproject.workflowdefinition;

/** Maps a workflow state to the label the UI shows while the workflow is in it. */
public record WorkflowStateMapping(State state, String value) {

  /** The states of a workflow instance, as in the old {@code WorkflowInstance.WorkflowState}. */
  public enum State {
    INSTANTIATED, RUNNING, STOPPED, PAUSED, SUCCEEDED, FAILED, FAILING
  }
}
