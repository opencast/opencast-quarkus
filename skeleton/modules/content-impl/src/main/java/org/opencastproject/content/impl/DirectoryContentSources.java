package org.opencastproject.content.impl;

import org.opencastproject.content.ContentChange;
import org.opencastproject.content.ContentSource;
import org.opencastproject.content.ContentSources;

import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import org.jboss.logging.Logger;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Directory backend for the content sources of all configured types ({@code opencast.content.sources.*}). Loads them at startup, announcing
 * every entry as {@code ADDED}, and starts the watchers if enabled.
 */
@ApplicationScoped
public class DirectoryContentSources implements ContentSources {

  private static final Logger logger = Logger.getLogger(DirectoryContentSources.class);

  @Inject
  ContentConfig config;

  @Inject
  Event<ContentChange> events;

  private final Map<String, DirectoryContentSource> sources = new TreeMap<>();
  private final List<ContentWatcher> watchers = new ArrayList<>();

  void onStart(@Observes @Priority(10) StartupEvent startup) {
    config.sources().forEach((type, source) -> {
      var directory = config.root().resolve(source.path());
      var extensions = new HashSet<String>();
      source.extensions().ifPresent(list -> list.forEach(e -> extensions.add(e.toLowerCase(Locale.ROOT))));
      sources.put(type, new DirectoryContentSource(type, directory, extensions, events::fire));
    });
    sources.values().forEach(source -> {
      int count = source.refresh();
      logger.infof("Content type '%s': %d entries in %s", source.type(), count, source.directory());
    });
    if (config.watch().enabled()) {
      for (DirectoryContentSource source : sources.values()) {
        try {
          watchers.add(new ContentWatcher(source, config.watch().debounce()));
        } catch (IOException e) {
          logger.errorf(e, "Cannot watch %s, changes need a restart", source.directory());
        }
      }
    }
  }

  void onStop(@Observes ShutdownEvent shutdown) throws IOException {
    for (ContentWatcher watcher : watchers) {
      watcher.close();
    }
  }

  @Override
  public Optional<ContentSource> source(String type) {
    return Optional.ofNullable(sources.get(type));
  }

  @Override
  public int refresh(String type) {
    return sources.get(require(type).type()).refresh();
  }
}
