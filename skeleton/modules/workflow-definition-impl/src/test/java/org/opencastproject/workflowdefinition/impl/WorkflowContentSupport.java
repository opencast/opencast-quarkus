package org.opencastproject.workflowdefinition.impl;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Stream;

/** Test helpers: fixture copying and a directory prepared before the application starts. */
final class WorkflowContentSupport {

  private WorkflowContentSupport() {
  }

  static void copyFixture(String fixture, Path target) throws IOException {
    Files.createDirectories(target.getParent());
    try (InputStream in = WorkflowContentSupport.class.getResourceAsStream("/fixtures/" + fixture)) {
      Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
    }
  }

  static void clean(Path dir) throws IOException {
    if (Files.exists(dir)) {
      try (Stream<Path> walk = Files.walk(dir)) {
        walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
      }
    }
  }

  /** Base for resources that fill {@code <root>/workflows} before the application starts. */
  abstract static class PrepareContent implements QuarkusTestResourceLifecycleManager {

    abstract String root();

    abstract void prepare(Path workflows) throws IOException;

    @Override
    public Map<String, String> start() {
      Path root = Path.of("target", root()).toAbsolutePath();
      try {
        clean(root);
        prepare(root.resolve("workflows"));
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
      return Map.of("opencast.content.root", root.toString());
    }

    @Override
    public void stop() {
    }
  }
}
