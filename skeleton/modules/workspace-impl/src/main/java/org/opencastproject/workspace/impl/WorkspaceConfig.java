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

package org.opencastproject.workspace.impl;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import io.smallrye.config.WithName;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;

/**
 * Configuration of the workspace (ADR-0004).
 * <p>
 * Old keys (custom.properties, no separate cfg file existed):
 * <ul>
 *   <li>{@code org.opencastproject.workspace.rootdir} &rarr; {@code opencast.workspace.root-dir}</li>
 *   <li>{@code org.opencastproject.workspace.cleanup.period} (seconds) &rarr;
 *       {@code opencast.workspace.cleanup.period}</li>
 *   <li>{@code org.opencastproject.workspace.cleanup.max.age} (seconds) &rarr;
 *       {@code opencast.workspace.cleanup.max-age}</li>
 *   <li>{@code org.opencastproject.storage.dir} &rarr; {@code opencast.shared-filesystem.storage-dir}</li>
 * </ul>
 * Durations accept plain numbers (seconds) like the old keys, or {@code 24h}, {@code 30d}, {@code PT1H}.
 */
@ConfigMapping(prefix = "opencast.workspace")
public interface WorkspaceConfig {

  /**
   * The workspace root directory. If unset, {@code <opencast.shared-filesystem.storage-dir>/workspace} is used (with a
   * warning, as before); startup fails if neither is set.
   */
  @WithName("root-dir")
  Optional<Path> rootDir();

  /**
   * After a file has been written to the working file repository, poll the repository (HTTP HEAD) until it sees the
   * file (or no longer sees it after a delete), at most two minutes. Only useful when the repository runs on another
   * node. New key; formerly only enabled by a test constructor.
   */
  @WithName("wait-for-resource")
  @WithDefault("false")
  boolean waitForResource();

  /** How long to wait before asking again if the file is not ready yet (HTTP 202 with a token). */
  @WithName("download-retry-interval")
  @WithDefault("60s")
  Duration downloadRetryInterval();

  /** Settings of the scheduled removal of old files. */
  Cleanup cleanup();

  interface Cleanup {

    /** How often old files are removed. Zero or negative disables the cleanup job. */
    @WithDefault("24h")
    Duration period();

    /**
     * Files in the workspace that were not modified for this long are removed. Zero deletes everything, a negative
     * value disables the cleanup. Values below two days are dangerous (running workflows may lose their files) and
     * are logged as a warning.
     */
    @WithName("max-age")
    @WithDefault("30d")
    Duration maxAge();
  }
}
