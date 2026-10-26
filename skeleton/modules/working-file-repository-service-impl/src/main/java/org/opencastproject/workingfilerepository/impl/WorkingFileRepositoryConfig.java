/*
 * Licensed to The Apereo Foundation under one or more contributor license
 * agreements. See the NOTICE file distributed with this work for additional
 * information regarding copyright ownership.
 *
 *
 * The Apereo Foundation licenses this file to you under the Educational
 * Community License, Version 2.0 (the "License"); you may not use this file
 * except in compliance with the License. You may obtain a copy of the License
 * at:
 *
 *   http://opensource.org/licenses/ecl2.txt
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.  See the
 * License for the specific language governing permissions and limitations under
 * the License.
 *
 */

package org.opencastproject.workingfilerepository.impl;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import io.smallrye.config.WithName;

/**
 * Configuration of the working file repository (ADR-0004).
 *
 * <p>Old keys: {@code etc/custom.properties} {@code org.opencastproject.file.repo.path} (or
 * {@code org.opencastproject.storage.dir} + "/files") and {@code org.opencastproject.server.url};
 * {@code etc/org.opencastproject.workingfilerepository.impl.WorkingFileRepository.cfg}
 * {@code filename.forbidden.pattern}; {@code custom.properties}
 * {@code org.opencastproject.working.file.repository.cleanup.{period,max.age,collections}}.
 */
@ConfigMapping(prefix = "opencast.working-file-repository")
public interface WorkingFileRepositoryConfig {

  /**
   * Root directory of the repository (old: org.opencastproject.file.repo.path, default storage dir + /files). The
   * default is derived from {@code opencast.storage.dir}.
   */
  @WithDefault("${opencast.storage.dir:data/opencast}/files")
  Path root();

  /** Public base URL of this server (old: org.opencastproject.server.url); URIs handed out are based on it. */
  @WithDefault("${opencast.server.url:http://localhost:8080}")
  String serverUrl();

  /** URL path below the server URL under which the repository is served (old: service path property). */
  @WithDefault("/files")
  String servicePath();

  /**
   * Regular expression for characters that are replaced by an underscore in file names (old:
   * filename.forbidden.pattern).
   */
  @WithName("filename-forbidden-pattern")
  @WithDefault("(^\\W|[^\\w-.]|\\.\\.|\\.$)")
  String filenameForbiddenPattern();

  Cleanup cleanup();

  /** Periodic removal of old files. Runs only if period, max-age and collections are all set. */
  interface Cleanup {

    /** How often the cleanup runs (old: ...cleanup.period, plain seconds; a plain number is still seconds here). */
    Optional<Duration> period();

    /** Files older than this many days are removed (old: ...cleanup.max.age, same unit). */
    @WithName("max-age-days")
    Optional<Integer> maxAgeDays();

    /** Collections that are cleaned up, besides the media package area (old: ...cleanup.collections). */
    Optional<List<String>> collections();
  }
}
