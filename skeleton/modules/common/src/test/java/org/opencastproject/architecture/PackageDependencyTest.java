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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Two architecture checks that run on the compiled classes:
 * <ul>
 *   <li>the package check records today's dependencies between the packages of this module (SPEC section 11, question
 *   4: {@code common} stays one subproject). A new or a vanished dependency fails the build until the recorded graph
 *   ({@code src/test/resources/package-dependencies.txt}) and the generated documentation ({@code PACKAGES.md}) are
 *   updated on purpose: {@code -Dpackage-graph.update=true},</li>
 *   <li>the banned-API check: no class may use a package that ADR-0011 bans (OSGi, Java EE {@code javax}, Spring, ...),
 *   and no library that is not recorded in {@code external-packages.txt} may creep in (a new library needs a
 *   decision, see AGENTS.md).</li>
 * </ul>
 * It uses the JDK's {@code jdeps}, so no library is needed for it.
 */
public class PackageDependencyTest {

  private static final boolean UPDATE = Boolean.getBoolean("package-graph.update");

  /** Packages (prefixes) that finished modules must not use, ADR-0011. */
  private static final List<String> BANNED_PREFIXES = List.of(
      "org.osgi.", "org.apache.felix.", "org.apache.karaf.",
      "org.springframework.",
      "org.slf4j.impl.", "org.slf4j.simple.", "org.apache.log4j.", "org.apache.logging.log4j.", "ch.qos.",
      "org.apache.commons.lang.", "org.apache.commons.collections.",
      "org.apache.cxf.", "org.glassfish.jersey.", "com.sun.jersey.",
      "com.mchange.", "org.eclipse.persistence.",
      // replaced when this module was ported
      "de.schlichtherle.");

  private static PackageGraph graph;
  private static Path module;

  @BeforeAll
  static void readClasses() throws IOException {
    module = Paths.get(System.getProperty("basedir", ".")).toAbsolutePath();
    graph = PackageGraph.read(PackageGraph.classesDirectory());
  }

  private static List<String> read(Path file) throws IOException {
    return Files.readAllLines(file, StandardCharsets.UTF_8).stream()
        .filter(l -> !l.isBlank() && !l.startsWith("#")).collect(Collectors.toList());
  }

  private static void write(Path file, String header, Iterable<String> lines) throws IOException {
    StringBuilder sb = new StringBuilder(header);
    lines.forEach(l -> sb.append(l).append('\n'));
    Files.createDirectories(file.getParent());
    Files.write(file, sb.toString().getBytes(StandardCharsets.UTF_8));
  }

  private static void compare(String what, Path file, List<String> actual, String header) throws IOException {
    if (UPDATE) {
      write(file, header, actual);
      return;
    }
    Set<String> expected = new TreeSet<>(read(file));
    Set<String> now = new TreeSet<>(actual);
    List<String> problems = new ArrayList<>();
    now.stream().filter(l -> !expected.contains(l)).forEach(l -> problems.add("new " + what + ": " + l));
    expected.stream().filter(l -> !now.contains(l)).forEach(l -> problems.add("gone " + what + ": " + l));
    assertTrue(problems.isEmpty(), () -> "The " + what + " of the module changed:\n" + String.join("\n", problems)
        + "\nIf that is intended, record it with -Dpackage-graph.update=true and review the diff of " + file.getFileName()
        + " and PACKAGES.md.");
  }

  @Test
  void packageDependenciesAreAsRecorded() throws IOException {
    compare("package dependency", module.resolve("src/test/resources/package-dependencies.txt"), graph.edges(),
        "# Dependencies between the packages of common: <from> -> <to>. Checked by PackageDependencyTest,\n"
            + "# see PACKAGES.md. Update with -Dpackage-graph.update=true.\n");
  }

  @Test
  void documentationIsCurrent() throws IOException {
    Path doc = module.resolve("PACKAGES.md");
    if (UPDATE) {
      Files.write(doc, graph.document().getBytes(StandardCharsets.UTF_8));
      return;
    }
    assertEquals(graph.document(), new String(Files.readAllBytes(doc), StandardCharsets.UTF_8),
        "PACKAGES.md is out of date, regenerate it with -Dpackage-graph.update=true");
  }

  @Test
  void onlyRecordedLibrariesAreUsed() throws IOException {
    compare("library package", module.resolve("src/test/resources/external-packages.txt"),
        new ArrayList<>(graph.externalPackages()),
        "# Third party packages (not the JDK) that common uses. A new library needs a decision (ADR-0011, AGENTS.md).\n"
            + "# Update with -Dpackage-graph.update=true.\n");
  }

  static List<String> bannedUsages(PackageGraph g) {
    List<String> violations = new ArrayList<>();
    g.external.forEach((from, targets) -> targets.forEach(to -> {
      String withDot = to + ".";
      boolean bannedPrefix = BANNED_PREFIXES.stream().anyMatch(withDot::startsWith);
      // javax.* is banned, except for the packages of the JDK (javax.xml.parsers, javax.sql, javax.crypto, ...);
      // those are not in g.external
      boolean javaEe = withDot.startsWith("javax.");
      if (bannedPrefix || javaEe) {
        violations.add(from + " uses " + to);
      }
    }));
    return violations;
  }

  @Test
  void noBannedApiIsUsed() {
    List<String> violations = bannedUsages(graph);
    assertTrue(violations.isEmpty(), () -> "Banned APIs (ADR-0011) are used:\n" + String.join("\n", violations));
  }

  /**
   * The check above must not be vacuous: classes that use banned packages are found. (jdeps does not see annotations
   * with source or class retention; the scan of the imports in the sources below covers them.)
   */
  @Test
  void bannedApiCheckFindsViolations(@org.junit.jupiter.api.io.TempDir Path dir) throws IOException {
    Path src = dir.resolve("src");
    Path out = Files.createDirectories(dir.resolve("out"));
    Files.createDirectories(src.resolve("org/osgi/framework"));
    Files.createDirectories(src.resolve("javax/annotation"));
    Files.createDirectories(src.resolve("javax/xml/parsers"));
    Files.createDirectories(src.resolve("org/opencastproject/fake"));
    Files.writeString(src.resolve("org/osgi/framework/Bundle.java"), "package org.osgi.framework; public class Bundle {}");
    Files.writeString(src.resolve("javax/annotation/Nonnull.java"), "package javax.annotation; @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)"
        + " public @interface Nonnull {}");
    Files.writeString(src.resolve("org/opencastproject/fake/Uses.java"),
        "package org.opencastproject.fake; import org.osgi.framework.Bundle; import javax.annotation.Nonnull;"
            + " public class Uses { Bundle b; @Nonnull Object o; javax.xml.parsers.DocumentBuilder d; }");
    var compiler = javax.tools.ToolProvider.getSystemJavaCompiler();
    assertEquals(0, compiler.run(null, null, null, "-d", out.toString(),
        src.resolve("org/osgi/framework/Bundle.java").toString(), src.resolve("javax/annotation/Nonnull.java").toString(),
        src.resolve("org/opencastproject/fake/Uses.java").toString()));
    // only the class under test is analysed, the stubs stand for the libraries
    Files.delete(out.resolve("org/osgi/framework/Bundle.class"));
    Files.delete(out.resolve("javax/annotation/Nonnull.class"));
    List<String> violations = bannedUsages(PackageGraph.read(out));
    assertEquals(List.of("org.opencastproject.fake uses javax.annotation", "org.opencastproject.fake uses org.osgi.framework"),
        violations.stream().sorted().collect(Collectors.toList()));
  }

  @Test
  void theSourcesDoNotMentionBannedPackages() throws IOException {
    // catches string constants and comments that still name the old APIs
    List<String> hits = new ArrayList<>();
    try (var files = Files.walk(module.resolve("src/main"))) {
      for (Path f : files.filter(Files::isRegularFile).collect(Collectors.toList())) {
        String name = f.getFileName().toString();
        if (!(name.endsWith(".java") || name.endsWith(".xml") || name.endsWith(".properties"))) {
          continue;
        }
        String text = new String(Files.readAllBytes(f), StandardCharsets.UTF_8);
        for (String banned : List.of("import org.osgi.", "import javax.xml.bind", "import javax.persistence",
            "import javax.servlet", "import javax.ws.rs", "import javax.annotation", "import org.springframework",
            "import org.eclipse.persistence", "import de.schlichtherle")) {
          if (text.contains(banned)) {
            hits.add(module.relativize(f) + ": " + banned);
          }
        }
      }
    }
    assertTrue(hits.isEmpty(), () -> "Banned imports in the sources:\n" + String.join("\n", hits));
  }
}
