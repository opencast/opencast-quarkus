package org.opencastproject.content.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.content.ContentChange;
import org.opencastproject.content.ContentChange.Kind;
import org.opencastproject.content.ContentEntry;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

class DirectoryContentSourceTest {

  @TempDir
  Path dir;

  final List<ContentChange> events = new ArrayList<>();
  DirectoryContentSource source;

  @BeforeEach
  void setUp() {
    source = new DirectoryContentSource("test", dir, Set.of("yaml"), events::add);
  }

  private void write(String name, String content, long seconds) throws IOException {
    Path file = dir.resolve(name);
    Files.createDirectories(file.getParent());
    Files.writeString(file, content);
    Files.setLastModifiedTime(file, FileTime.fromMillis(seconds * 1000));
  }

  @Test
  void firstRefreshAnnouncesEverythingAsAdded() throws IOException {
    write("b.yaml", "b", 1);
    write("sub/a.yaml", "a", 1);
    write("ignored.txt", "x", 1);
    write(".hidden.yaml", "x", 1);

    assertEquals(2, source.refresh());

    assertEquals(List.of(new ContentChange("test", "b.yaml", Kind.ADDED),
        new ContentChange("test", "sub/a.yaml", Kind.ADDED)), events);
    assertEquals(List.of("b.yaml", "sub/a.yaml"), source.list().stream().map(ContentEntry::id).toList());
    assertEquals("a", source.get("sub/a.yaml").orElseThrow().text());
  }

  @Test
  void changeAndRemovalAreAnnounced() throws IOException {
    write("a.yaml", "one", 1);
    source.refresh();
    events.clear();

    assertEquals(0, source.refresh());

    write("a.yaml", "two", 2);
    source.refresh();
    assertEquals(List.of(new ContentChange("test", "a.yaml", Kind.CHANGED)), events);
    assertEquals("two", source.get("a.yaml").orElseThrow().text());

    events.clear();
    Files.delete(dir.resolve("a.yaml"));
    source.refresh();
    assertEquals(List.of(new ContentChange("test", "a.yaml", Kind.REMOVED)), events);
    assertTrue(source.get("a.yaml").isEmpty());
    assertTrue(source.list().isEmpty());
  }

  @Test
  void missingDirectoryIsEmptyAndAppearsLater() throws IOException {
    source = new DirectoryContentSource("test", dir.resolve("later"), Set.of(), events::add);
    assertEquals(0, source.refresh());
    write("later/x.txt", "x", 1);
    assertEquals(1, source.refresh());
    assertFalse(events.isEmpty());
  }

  @Test
  void failingConsumerDoesNotHideOtherChanges() throws IOException {
    List<String> seen = new ArrayList<>();
    source = new DirectoryContentSource("test", dir, Set.of(), change -> {
      seen.add(change.id());
      if (change.id().equals("a.yaml")) {
        throw new IllegalStateException("boom");
      }
    });
    write("a.yaml", "a", 1);
    write("b.yaml", "b", 1);
    source.refresh();
    assertEquals(List.of("a.yaml", "b.yaml"), seen);
  }
}
