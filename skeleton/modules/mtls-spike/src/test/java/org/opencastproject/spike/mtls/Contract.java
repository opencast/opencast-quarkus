package org.opencastproject.spike.mtls;

import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads contract/endpoints.yaml (path given by the system property {@code contract.endpoints}). */
final class Contract {

  /** A path the application serves, and whether it must be restricted to nodes. */
  record Served(String path, boolean needsCertificate) { }

  /**
   * One HTTP method on one JAX-RS style path ({@code /a/{id}/b}); {@code method} is {@code *} if unspecified.
   * {@code internalPath} is the node-to-node alias (/internal/...) recorded by the inventory, or null.
   */
  record Endpoint(String method, String path, String classification, String source, String internalPath) {

    boolean internal() {
      return "internal".equals(classification);
    }

    /** Catch-all roots such as {@code /{path: .*}} cannot be stubbed meaningfully. */
    boolean startsWithVariable() {
      return path.startsWith("/{");
    }

    /**
     * The paths the application has to serve for this endpoint: the /internal alias (certificate required), and the
     * endpoint's own path unless it is internal and has an alias (then it moved). An internal endpoint without alias
     * stays on its own path and needs a certificate there; an external one is open.
     */
    List<Served> served() {
      List<Served> result = new ArrayList<>();
      if (internalPath != null) {
        result.add(new Served(internalPath, true));
      }
      if (!internal() || internalPath == null) {
        result.add(new Served(path, internal()));
      }
      return result;
    }
  }

  private static final Pattern VARIABLE = Pattern.compile("\\{[^}:]*(?::\\s*([\\w|]+))?\\}");

  private Contract() { }

  /** A concrete request path: template variables get a fixed segment (the first alternative of {@code a|b}). */
  static String concrete(String path) {
    Matcher m = VARIABLE.matcher(path);
    String replaced = m.replaceAll(r -> {
      String alternatives = m.group(1);
      String first = alternatives == null ? "" : alternatives.split("\\|")[0];
      return first.isEmpty() ? "x1" : first;
    });
    return replaced.replaceAll("\\{[^}]*\\}", "x1").replace("**", "x1").replace("*", "x1");
  }

  /** Regex for a Vert.x route: variables match anything, stars too, the rest is literal. */
  static String routeRegex(String path) {
    StringBuilder out = new StringBuilder();
    int i = 0;
    while (i < path.length()) {
      char c = path.charAt(i);
      if (c == '{') {
        out.append(".+"); // the constraint of {name:regex} is irrelevant for permissions
        i = path.indexOf('}', i) + 1;
      } else if (c == '*') {
        out.append(".*");
        i++;
      } else {
        out.append(Pattern.quote(String.valueOf(c)));
        i++;
      }
    }
    return out.toString();
  }

  @SuppressWarnings("unchecked")
  static List<Endpoint> read() {
    try (var in = Files.newInputStream(Path.of(System.getProperty("contract.endpoints")))) {
      Map<String, Object> doc = new Yaml().load(in);
      List<Endpoint> result = new ArrayList<>();
      for (Map<String, Object> clazz : (List<Map<String, Object>>) doc.get("classes")) {
        var endpoints = (List<Map<String, Object>>) clazz.get("endpoints");
        for (Map<String, Object> e : endpoints == null ? List.<Map<String, Object>>of() : endpoints) {
          result.add(new Endpoint((String) e.get("method"), (String) e.get("path"), (String) e.get("classification"),
              clazz.get("module") + "/" + clazz.get("class"), (String) e.get("internal_path")));
        }
      }
      // servlets, static aliases and manually added paths: one path (pattern) each, any method
      addSimple(result, (List<Map<String, Object>>) doc.get("servlets"), "pattern");
      addSimple(result, (List<Map<String, Object>>) doc.get("static_aliases"), "alias");
      addSimple(result, (List<Map<String, Object>>) doc.get("manual"), "pattern");
      return result;
    } catch (IOException e) {
      throw new IllegalStateException("cannot read the endpoint inventory", e);
    }
  }

  private static void addSimple(List<Endpoint> into, List<Map<String, Object>> entries, String key) {
    if (entries == null) {
      return;
    }
    for (Map<String, Object> e : entries) {
      into.add(new Endpoint("*", (String) e.get(key), (String) e.get("classification"), (String) e.get("module"),
          (String) e.get("internal_path")));
    }
  }
}
