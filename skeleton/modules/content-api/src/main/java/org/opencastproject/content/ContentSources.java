package org.opencastproject.content;

import java.util.Optional;

/** The {@link ContentSource}s of all configured content types. Inject this to reach the source of a type. */
public interface ContentSources {

  Optional<ContentSource> source(String type);

  /** The source of the given type; fails when the type is not configured. */
  default ContentSource require(String type) {
    return source(type).orElseThrow(() -> new IllegalStateException(
        "No content type '" + type + "' configured; set opencast.content.sources." + type + ".path"));
  }

  /**
   * Looks at the backend now and fires the {@link ContentChange} events for what differs from the last look. This is
   * what a watcher does when it sees a change; call it to pick up changes without a watcher.
   *
   * @return the number of events fired
   */
  int refresh(String type);
}
