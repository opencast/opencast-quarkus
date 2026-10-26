package org.opencastproject.content.impl;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Where user-authored content lives (ADR-0004). Each content type is declared by the module that consumes it, with a
 * default in that module's {@code META-INF/microprofile-config.properties}, e.g.
 * {@code opencast.content.sources.workflows.path=workflows}. Operators override the keys like any other config.
 */
@ConfigMapping(prefix = "opencast.content")
public interface ContentConfig {

  /** Base directory for sources with a relative path. */
  @WithDefault("etc")
  Path root();

  Watch watch();

  /** Content types by name. */
  Map<String, Source> sources();

  interface Source {

    /** Directory, relative to {@link ContentConfig#root()} unless absolute. */
    Path path();

    /** File extensions (without dot) to pick up; all regular files when absent. */
    Optional<List<String>> extensions();
  }

  interface Watch {

    /** Detect changes while running and fire {@code ContentChange} events. Off by default (restart-only). */
    @WithDefault("false")
    boolean enabled();

    /** Quiet period after a file system event before the directory is rescanned. */
    @WithDefault("500ms")
    Duration debounce();
  }
}
