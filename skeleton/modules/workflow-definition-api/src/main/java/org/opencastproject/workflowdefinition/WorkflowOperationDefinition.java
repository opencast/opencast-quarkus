package org.opencastproject.workflowdefinition;

import java.util.Map;

/**
 * One operation of a workflow definition. Defaults are those of the old implementation: fail on error, one attempt,
 * no retry strategy.
 *
 * @param executeCondition   the {@code if} attribute, may be {@code null}
 * @param skipCondition      the {@code unless} attribute, may be {@code null}
 * @param configurations     ordered; for duplicate keys the first one wins, as before
 */
public record WorkflowOperationDefinition(
    String id,
    String description,
    boolean failWorkflowOnException,
    String executeCondition,
    String skipCondition,
    String exceptionHandlingWorkflow,
    Map<String, String> configurations,
    int maxAttempts,
    RetryStrategy retryStrategy) {

  public enum RetryStrategy {
    NONE, RETRY, HOLD
  }
}
