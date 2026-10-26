package org.opencastproject.content.impl;

import org.opencastproject.content.ContentChange;
import org.opencastproject.content.ContentEntry;
import org.opencastproject.content.ContentSource;

import org.jboss.logging.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Content kept in a directory (recursively). Changes are found by {@link #refresh()}, which compares the directory to
 * the previous snapshot and announces the differences; startup, the optional {@link ContentWatcher} and tests all use
 * that one path.
 */
public class DirectoryContentSource implements ContentSource {

  private static final Logger logger = Logger.getLogger(DirectoryContentSource.class);

  private record Stamp(long modified, long size) { }

  private final String type;
  private final Path directory;
  private final Set<String> extensions;
  private final Consumer<ContentChange> sink;

  private Map<String, Stamp> snapshot = new TreeMap<>();

  /**
   * @param extensions extensions without dot that are picked up; empty for all files
   * @param sink       receives the change announcements, e.g. {@code event::fire}
   */
  public DirectoryContentSource(String type, Path directory, Set<String> extensions, Consumer<ContentChange> sink) {
    this.type = type;
    this.directory = directory.toAbsolutePath().normalize();
    this.extensions = extensions;
    this.sink = sink;
  }

  @Override
  public String type() {
    return type;
  }

  public Path directory() {
    return directory;
  }

  @Override
  public synchronized List<ContentEntry> list() {
    List<ContentEntry> result = new ArrayList<>();
    for (String id : snapshot.keySet()) {
      result.add(entry(id));
    }
    return result;
  }

  @Override
  public synchronized Optional<ContentEntry> get(String id) {
    return snapshot.containsKey(id) ? Optional.of(entry(id)) : Optional.empty();
  }

  /**
   * Rescans the directory and fires one event per added, changed or removed entry (ids in sorted order, so the
   * startup order is deterministic). A missing directory counts as empty.
   *
   * @return the number of events fired
   */
  public synchronized int refresh() {
    Map<String, Stamp> current = scan();
    List<ContentChange> changes = new ArrayList<>();
    current.forEach((id, stamp) -> {
      Stamp old = snapshot.get(id);
      if (old == null) {
        changes.add(new ContentChange(type, id, ContentChange.Kind.ADDED));
      } else if (!old.equals(stamp)) {
        changes.add(new ContentChange(type, id, ContentChange.Kind.CHANGED));
      }
    });
    snapshot.keySet().stream().filter(id -> !current.containsKey(id))
        .forEach(id -> changes.add(new ContentChange(type, id, ContentChange.Kind.REMOVED)));
    snapshot = current;
    for (ContentChange change : changes) {
      try {
        sink.accept(change);
      } catch (RuntimeException e) {
        // one failing consumer must not hide the other changes
        logger.errorf(e, "Handling of %s failed", change);
      }
    }
    return changes.size();
  }

  private Map<String, Stamp> scan() {
    Map<String, Stamp> found = new TreeMap<>();
    if (!Files.isDirectory(directory)) {
      logger.debugf("Content directory %s of type '%s' does not exist", directory, type);
      return found;
    }
    try (Stream<Path> files = Files.walk(directory)) {
      files.filter(Files::isRegularFile).filter(this::accepted).forEach(file -> {
        try {
          found.put(idOf(file), new Stamp(Files.getLastModifiedTime(file).toMillis(), Files.size(file)));
        } catch (IOException e) {
          logger.warnf("Skipping %s: %s", file, e.getMessage()); // e.g. deleted while scanning
        }
      });
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read content directory " + directory, e);
    }
    return found;
  }

  private boolean accepted(Path file) {
    String name = file.getFileName().toString();
    if (name.startsWith(".")) {
      return false; // editor temp and hidden files
    }
    if (extensions.isEmpty()) {
      return true;
    }
    int dot = name.lastIndexOf('.');
    return dot >= 0 && extensions.contains(name.substring(dot + 1).toLowerCase());
  }

  private String idOf(Path file) {
    return directory.relativize(file).toString().replace('\\', '/');
  }

  private ContentEntry entry(String id) {
    Path file = directory.resolve(id);
    Stamp stamp = snapshot.get(id);
    return new ContentEntry() {
      @Override
      public String id() {
        return id;
      }

      @Override
      public Instant lastModified() {
        return Instant.ofEpochMilli(stamp.modified());
      }

      @Override
      public InputStream open() throws IOException {
        return Files.newInputStream(file);
      }
    };
  }
}
