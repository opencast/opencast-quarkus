/*
 * Licensed to The Apereo Foundation under one or more contributor license
 * agreements. See the NOTICE file distributed with this work for additional
 * information regarding copyright ownership.
 *
 *
 * The Apereo Foundation licenses this file to you under the Educational
 * Community License, Version 2.0 (the "License"); you may not use this file
 * except in compliance with the License. You may obtain a copy of the License
 * at:
 *
 *   http://opensource.org/licenses/ecl2.txt
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.  See the
 * License for the specific language governing permissions and limitations under
 * the License.
 *
 */
package org.opencastproject.architecture;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.spi.ToolProvider;
import java.util.stream.Collectors;

/**
 * The dependencies between the packages of this module and from them to everything else, read from the compiled
 * classes with the JDK's own {@code jdeps} (no additional library, ADR-0011).
 */
final class PackageGraph {

  static final String ROOT = "org.opencastproject.";

  /** package to the packages of this project that it uses */
  final Map<String, Set<String>> internal = new TreeMap<>();
  /** package to the packages of other libraries (not the JDK, not this project) that it uses */
  final Map<String, Set<String>> external = new TreeMap<>();
  /** class level dependencies between different packages of this project: "from-package -> to-package" to classes */
  final Map<String, Set<String>> classEdges = new TreeMap<>();
  /** package to the number of classes in it */
  final Map<String, Integer> classes = new TreeMap<>();

  /** The packages that the running JDK exports; everything else below javax is a Java EE package. */
  private static final Set<String> JDK_PACKAGES = ModuleLayer.boot().modules().stream()
      .flatMap(m -> m.getPackages().stream()).collect(Collectors.toSet());

  static Path classesDirectory() {
    try {
      return Paths.get(PackageGraph.class.getClassLoader()
          .getResource("org/opencastproject/util/IoSupport.class").toURI()).getParent().getParent().getParent()
          .getParent();
    } catch (URISyntaxException e) {
      throw new IllegalStateException(e);
    }
  }

  static PackageGraph read(Path classes) throws IOException {
    ToolProvider jdeps = ToolProvider.findFirst("jdeps").orElseThrow(
        () -> new IllegalStateException("jdeps is not available, run the tests with a JDK"));
    StringWriter out = new StringWriter();
    StringWriter err = new StringWriter();
    int rc = jdeps.run(new PrintWriter(out), new PrintWriter(err), "-verbose:class", "-filter:none",
        classes.toString());
    if (rc != 0) {
      throw new IOException("jdeps failed: " + err);
    }
    PackageGraph g = new PackageGraph();
    Set<String> seen = new HashSet<>();
    for (String line : out.toString().split("\n")) {
      if (!line.startsWith("   ") || !line.contains(" -> ")) {
        continue;
      }
      String[] sides = line.trim().split(" -> ", 2);
      String from = sides[0].trim();
      String to = sides[1].trim().split("\\s+")[0];
      String fromPackage = packageOf(from);
      if (seen.add(from) && !from.contains("$")) {
        g.classes.merge(fromPackage, 1, Integer::sum);
      }
      g.internal.computeIfAbsent(fromPackage, k -> new TreeSet<>());
      String toPackage = packageOf(to);
      if (to.startsWith(ROOT)) {
        if (!toPackage.equals(fromPackage)) {
          g.internal.get(fromPackage).add(toPackage);
          g.classEdges.computeIfAbsent(fromPackage + " -> " + toPackage, k -> new TreeSet<>())
              .add(from.substring(fromPackage.length() + 1) + " -> " + to.substring(toPackage.length() + 1));
        }
      } else if (!isJdk(toPackage)) {
        g.external.computeIfAbsent(fromPackage, k -> new TreeSet<>()).add(toPackage);
      }
    }
    return g;
  }

  static String packageOf(String className) {
    int i = className.lastIndexOf('.');
    return i < 0 ? "" : className.substring(0, i);
  }

  static boolean isJdk(String pkg) {
    return JDK_PACKAGES.contains(pkg);
  }

  /** The first name below {@code org.opencastproject}: {@code util} for {@code org.opencastproject.util.data}. */
  static String group(String pkg) {
    String rest = pkg.substring(ROOT.length());
    int i = rest.indexOf('.');
    return i < 0 ? rest : rest.substring(0, i);
  }

  Map<String, Set<String>> byGroup() {
    Map<String, Set<String>> result = new TreeMap<>();
    internal.forEach((from, tos) -> {
      Set<String> targets = result.computeIfAbsent(group(from), k -> new TreeSet<>());
      for (String to : tos) {
        if (!group(to).equals(group(from))) {
          targets.add(group(to));
        }
      }
    });
    return result;
  }

  /** All third party packages used anywhere in the module. */
  Set<String> externalPackages() {
    return external.values().stream().flatMap(Set::stream).collect(Collectors.toCollection(TreeSet::new));
  }

  /** The edges, one per line: {@code from -> to}. */
  List<String> edges() {
    List<String> lines = new ArrayList<>();
    internal.forEach((from, tos) -> tos.forEach(to -> lines.add(from + " -> " + to)));
    return lines;
  }

  /** The strongly connected components with more than one node (Tarjan). */
  static List<List<String>> cycles(Map<String, Set<String>> graph) {
    Map<String, Integer> index = new HashMap<>();
    Map<String, Integer> low = new HashMap<>();
    Deque<String> stack = new ArrayDeque<>();
    Set<String> onStack = new HashSet<>();
    List<List<String>> result = new ArrayList<>();
    int[] counter = {0};
    Set<String> nodes = new TreeSet<>(graph.keySet());
    graph.values().forEach(nodes::addAll);
    for (String n : nodes) {
      if (!index.containsKey(n)) {
        connect(n, graph, index, low, stack, onStack, counter, result);
      }
    }
    result.forEach(Collections::sort);
    result.sort((a, b) -> a.get(0).compareTo(b.get(0)));
    return result;
  }

  private static void connect(String v, Map<String, Set<String>> graph, Map<String, Integer> index,
      Map<String, Integer> low, Deque<String> stack, Set<String> onStack, int[] counter, List<List<String>> result) {
    index.put(v, counter[0]);
    low.put(v, counter[0]);
    counter[0]++;
    stack.push(v);
    onStack.add(v);
    for (String w : graph.getOrDefault(v, Collections.emptySet())) {
      if (!index.containsKey(w)) {
        connect(w, graph, index, low, stack, onStack, counter, result);
        low.put(v, Math.min(low.get(v), low.get(w)));
      } else if (onStack.contains(w)) {
        low.put(v, Math.min(low.get(v), index.get(w)));
      }
    }
    if (low.get(v).equals(index.get(v))) {
      List<String> component = new ArrayList<>();
      String w;
      do {
        w = stack.pop();
        onStack.remove(w);
        component.add(w);
      } while (!w.equals(v));
      if (component.size() > 1) {
        result.add(component);
      }
    }
  }

  /** PACKAGES.md */
  String document() {
    StringBuilder sb = new StringBuilder();
    Map<String, Set<String>> groups = byGroup();
    Map<String, Set<String>> usedBy = new TreeMap<>();
    groups.keySet().forEach(g -> usedBy.put(g, new TreeSet<>()));
    groups.forEach((from, tos) -> tos.forEach(to -> usedBy.computeIfAbsent(to, k -> new TreeSet<>()).add(from)));

    sb.append("# Package structure of `common`\n\n");
    sb.append("<!-- Generated by PackageDependencyTest. Do not edit; after a deliberate change run\n");
    sb.append("     ../../mvnw -pl modules/common test -Dtest=PackageDependencyTest -Dpackage-graph.update=true -->\n\n");
    sb.append("`common` is one subproject (decision 2026-10-15, SPEC section 11 question 4). This file records the\n");
    sb.append("dependencies between its packages as they are today, so that a later split into subprojects is\n");
    sb.append("mechanical. `PackageDependencyTest` fails when a package starts (or stops) depending on another one and\n");
    sb.append("when a library is used that was not used before; the recorded edges are in\n");
    sb.append("`src/test/resources/package-dependencies.txt`, the libraries in `external-packages.txt`.\n\n");

    sb.append("## Groups (first level below `org.opencastproject`)\n\n");
    sb.append("| Group | Packages | Classes | Depends on | Used by |\n|---|---|---|---|---|\n");
    Map<String, List<String>> members = new TreeMap<>();
    classes.keySet().forEach(p -> members.computeIfAbsent(group(p), k -> new ArrayList<>()).add(p));
    for (String g : members.keySet()) {
      int n = members.get(g).stream().mapToInt(classes::get).sum();
      sb.append("| `").append(g).append("` | ").append(members.get(g).size()).append(" | ").append(n).append(" | ")
          .append(codeList(groups.getOrDefault(g, Collections.emptySet()))).append(" | ")
          .append(codeList(usedBy.getOrDefault(g, Collections.emptySet()))).append(" |\n");
    }

    sb.append("\n```mermaid\nflowchart LR\n");
    groups.forEach((from, tos) -> tos.forEach(to -> sb.append("  ").append(from).append(" --> ").append(to)
        .append("\n")));
    sb.append("```\n\n");

    sb.append("## Cycles\n\n");
    sb.append("Groups that depend on each other (directly or through others) cannot be moved into separate\n");
    sb.append("subprojects without breaking the cycle first.\n\n");
    appendCycles(sb, "Groups", cycles(groups));
    appendCycles(sb, "Packages", cycles(internal));

    sb.append("## What ties `util` to the higher groups\n\n");
    sb.append("`util` is meant to be the bottom layer but uses classes of other groups; these are the class level\n");
    sb.append("dependencies that a split has to remove or move (a class moves to the group it belongs to, or an\n");
    sb.append("interface is extracted):\n\n");
    classEdges.forEach((edge, pairs) -> {
      String from = edge.substring(0, edge.indexOf(" -> "));
      String to = edge.substring(edge.indexOf(" -> ") + 4);
      if ("util".equals(group(from)) && !"util".equals(group(to))) {
        sb.append("- `").append(edge.replace(ROOT, "")).append("`: ")
            .append(pairs.stream().map(x -> "`" + x + "`").collect(Collectors.joining(", "))).append("\n");
      }
    });
    sb.append("\n");

    sb.append("## Packages\n\n");
    sb.append("| Package | Classes | Depends on (packages of `common`) |\n|---|---|---|\n");
    for (String p : classes.keySet()) {
      sb.append("| `").append(p.substring(ROOT.length())).append("` | ").append(classes.get(p)).append(" | ")
          .append(codeList(internal.getOrDefault(p, Collections.emptySet()).stream()
              .map(x -> x.substring(ROOT.length())).collect(Collectors.toCollection(TreeSet::new))))
          .append(" |\n");
    }

    sb.append("\n## Libraries used\n\n");
    sb.append("Third party packages (not the JDK) used anywhere in `common`:\n\n");
    Map<String, Set<String>> byLibrary = new TreeMap<>();
    externalPackages().forEach(p -> byLibrary.computeIfAbsent(library(p), k -> new TreeSet<>()).add(p));
    byLibrary.forEach((lib, pkgs) -> sb.append("- `").append(lib).append("`: ")
        .append(String.join(", ", pkgs.stream().map(x -> "`" + x + "`").collect(Collectors.toList()))).append("\n"));
    return sb.toString();
  }

  private static void appendCycles(StringBuilder sb, String title, List<List<String>> cycles) {
    sb.append("**").append(title).append(":** ");
    if (cycles.isEmpty()) {
      sb.append("none\n\n");
      return;
    }
    sb.append("\n\n");
    for (List<String> c : cycles) {
      sb.append("- ").append(String.join(", ", c.stream().map(x -> "`" + x.replace(ROOT, "") + "`")
          .collect(Collectors.toList()))).append("\n");
    }
    sb.append("\n");
  }

  /** A readable name for the library a package belongs to. */
  static String library(String pkg) {
    String[] known = {"org.apache.commons.lang3", "org.apache.commons.io", "org.apache.commons.codec",
        "org.apache.http", "org.json.simple", "org.codehaus.jettison", "org.slf4j", "org.joda.time",
        "com.google.common", "com.google.gson", "freemarker", "jakarta.xml.bind", "jakarta.ws.rs", "jakarta.persistence",
        "jakarta.servlet", "jakarta.inject", "jakarta.enterprise", "jakarta.annotation", "io.quarkus", "io.smallrye",
        "org.eclipse.microprofile", "org.w3c", "org.xml"};
    for (String k : known) {
      if (pkg.equals(k) || pkg.startsWith(k + ".")) {
        return k;
      }
    }
    String[] parts = pkg.split("\\.");
    return String.join(".", Arrays.copyOf(parts, Math.min(parts.length, 3)));
  }

  private static String codeList(Set<String> items) {
    return items.isEmpty() ? "" : items.stream().map(i -> "`" + i + "`").collect(Collectors.joining(", "));
  }
}
