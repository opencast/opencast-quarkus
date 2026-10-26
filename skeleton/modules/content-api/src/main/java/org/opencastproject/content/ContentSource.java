package org.opencastproject.content;

import java.util.List;
import java.util.Optional;

/**
 * Read access to one kind of user-authored content (workflows, encoding profiles, list providers, templates, ...),
 * see ADR-0004. Consumers never read the files themselves.
 * <p>
 * Changes are announced as CDI events of type {@link ContentChange}; the first load at startup uses the same path
 * (every entry is announced as {@link ContentChange.Kind#ADDED}). Consumers observe the events, filter by
 * {@link ContentChange#type()} and call {@link #get(String)} to read the new state. Obtain the source of a type from
 * {@code ContentSources}.
 */
public interface ContentSource {

  /** The content type this source serves, e.g. {@code workflows}. */
  String type();

  /** All entries currently available, ordered by id. */
  List<ContentEntry> list();

  /** The entry with the given id (as found in {@link ContentEntry#id()}), if it exists. */
  Optional<ContentEntry> get(String id);
}
