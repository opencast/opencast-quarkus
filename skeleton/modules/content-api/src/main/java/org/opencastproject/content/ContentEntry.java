package org.opencastproject.content;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;

/**
 * One piece of content. The id is unique within a content type and stable across restarts; for the directory backend it
 * is the path relative to the content directory, with {@code /} as separator.
 */
public interface ContentEntry {

  String id();

  /** Last modification as reported by the backend. */
  Instant lastModified();

  /** Opens the content. The caller closes the stream. */
  InputStream open() throws IOException;

  default String text() throws IOException {
    try (InputStream in = open()) {
      return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
    }
  }
}
