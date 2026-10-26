package org.opencastproject.workflowdefinition.impl;

import org.opencastproject.workflowdefinition.WorkflowDefinition;
import org.opencastproject.workflowdefinition.WorkflowOperationDefinition;
import org.opencastproject.workflowdefinition.WorkflowOperationDefinition.RetryStrategy;
import org.opencastproject.workflowdefinition.WorkflowStateMapping;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads the workflow YAML format unchanged. The old parser binds the document to JAXB-annotated classes; this reads
 * the same keys from the tree, because the JAXB classes belong to the workflow API that is not ported yet. Keys and
 * defaults follow {@code WorkflowDefinitionImpl} / {@code WorkflowOperationDefinitionImpl}:
 * <ul>
 *   <li>definition: id, title, organization, tags, roles, description, displayOrder, configuration_panel,
 *       configuration_panel_json, operations, state-mappings;</li>
 *   <li>operation: id, description, fail-on-error (default true), if, unless, exception-handler-workflow,
 *       configurations (list of one-entry maps, values read as text), max-attempts (default 1), retry-strategy
 *       (default none).</li>
 * </ul>
 * Unknown keys are rejected, as by the old mapper (Jackson's default), so the same files are valid.
 */
final class YamlWorkflowParser {

  private static final YAMLMapper MAPPER = new YAMLMapper();

  private static final List<String> DEFINITION_KEYS = List.of("id", "title", "organization", "tags", "roles",
      "description", "displayOrder", "configuration_panel", "configuration_panel_json", "operations",
      "state-mappings");
  private static final List<String> OPERATION_KEYS = List.of("id", "description", "fail-on-error", "if", "unless",
      "exception-handler-workflow", "configurations", "max-attempts", "retry-strategy");

  private YamlWorkflowParser() {
  }

  static WorkflowDefinition parse(InputStream in) throws IOException {
    JsonNode root = MAPPER.readTree(in);
    if (root == null || !root.isObject()) {
      throw new IOException("A workflow definition must be a YAML mapping");
    }
    checkKeys(root, DEFINITION_KEYS, "workflow definition");
    String id = text(root, "id");
    if (id == null || id.isBlank()) {
      throw new IOException("Workflow definition without id");
    }

    List<WorkflowOperationDefinition> operations = new ArrayList<>();
    for (JsonNode op : root.path("operations")) {
      operations.add(operation(op));
    }
    List<WorkflowStateMapping> mappings = new ArrayList<>();
    for (JsonNode node : root.path("state-mappings")) {
      String state = text(node, "state");
      if (state == null) {
        throw new IOException("State mapping without state in workflow '" + id + "'");
      }
      try {
        mappings.add(new WorkflowStateMapping(
            WorkflowStateMapping.State.valueOf(state.toUpperCase(Locale.ROOT)), text(node, "value")));
      } catch (IllegalArgumentException e) {
        throw new IOException("Unknown workflow state '" + state + "' in workflow '" + id + "'", e);
      }
    }
    return new WorkflowDefinition(id, text(root, "title"), text(root, "description"), text(root, "organization"),
        root.path("displayOrder").asInt(0), strings(root.path("tags")), strings(root.path("roles")),
        text(root, "configuration_panel"), text(root, "configuration_panel_json"), List.copyOf(operations),
        List.copyOf(mappings));
  }

  private static WorkflowOperationDefinition operation(JsonNode op) throws IOException {
    if (!op.isObject()) {
      throw new IOException("An operation must be a YAML mapping");
    }
    checkKeys(op, OPERATION_KEYS, "operation");
    Map<String, String> configurations = new LinkedHashMap<>();
    for (JsonNode entry : op.path("configurations")) {
      var fields = entry.fields();
      if (fields.hasNext()) {
        // like the old deserializer: only the first key of each list item, value as text
        var first = fields.next();
        configurations.putIfAbsent(first.getKey(), first.getValue().asText());
      }
    }
    String retry = text(op, "retry-strategy");
    RetryStrategy strategy;
    try {
      strategy = retry == null ? RetryStrategy.NONE : RetryStrategy.valueOf(retry.toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new IOException("Unknown retry strategy '" + retry + "'", e);
    }
    return new WorkflowOperationDefinition(text(op, "id"), text(op, "description"),
        op.path("fail-on-error").asBoolean(true), text(op, "if"), text(op, "unless"),
        text(op, "exception-handler-workflow"), Collections.unmodifiableMap(configurations),
        op.path("max-attempts").asInt(1), strategy);
  }

  private static void checkKeys(JsonNode node, List<String> known, String what) throws IOException {
    for (var names = node.fieldNames(); names.hasNext();) {
      String name = names.next();
      if (!known.contains(name)) {
        throw new IOException("Unknown key '" + name + "' in " + what);
      }
    }
  }

  private static String text(JsonNode node, String key) {
    JsonNode value = node.get(key);
    return value == null || value.isNull() ? null : value.asText();
  }

  private static List<String> strings(JsonNode node) {
    List<String> result = new ArrayList<>();
    node.forEach(n -> result.add(n.asText()));
    return List.copyOf(result);
  }
}
