package org.opencastproject.content.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.content.ContentChange;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

class ContentWatcherTest {

  @TempDir
  Path dir;

  @Test
  void fileSystemChangeProducesEvent() throws Exception {
    List<ContentChange> events = new CopyOnWriteArrayList<>();
    var source = new DirectoryContentSource("test", dir, Set.of(), events::add);
    source.refresh();
    try (var watcher = new ContentWatcher(source, Duration.ofMillis(100))) {
      Files.writeString(dir.resolve("new.yaml"), "x");
      // the JDK watch service on macOS polls every ~10 s, so be generous
      long deadline = System.currentTimeMillis() + 30_000;
      while (events.isEmpty() && System.currentTimeMillis() < deadline) {
        Thread.sleep(100);
      }
    }
    assertEquals(List.of(new ContentChange("test", "new.yaml", ContentChange.Kind.ADDED)), events);
    assertTrue(source.get("new.yaml").isPresent());
  }
}
