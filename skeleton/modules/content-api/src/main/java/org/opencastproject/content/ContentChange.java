package org.opencastproject.content;

/**
 * CDI event: an entry of a content type appeared, changed or disappeared. Delivered synchronously, in the thread that
 * detected the change (startup, watcher or an explicit refresh).
 *
 * @param type content type, as in {@link ContentSource#type()}
 * @param id   entry id, as in {@link ContentEntry#id()}
 * @param kind what happened
 */
public record ContentChange(String type, String id, Kind kind) {

  public enum Kind {
    ADDED, CHANGED, REMOVED
  }
}
