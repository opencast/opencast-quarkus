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

package org.opencastproject.assetmanager.util;

import io.smallrye.config.ConfigMapping;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Where an asset manager and the distribution download directory may be reached through the local (shared) file
 * system. Replaces the keys read from the OSGi bundle context by the old {@code AssetPathUtils} and
 * {@code DistributionPathUtils}.
 * <p>
 * Old keys (custom.properties): {@code org.opencastproject.storage.dir}, {@code org.opencastproject.episode.rootdir}
 * and {@code org.opencastproject.episode.rootdir.1..n}, {@code org.opencastproject.download.directory},
 * {@code org.opencastproject.download.url}.
 */
@ConfigMapping(prefix = "opencast.shared-filesystem")
public interface SharedFilesystemConfig {

  /**
   * The main storage directory ({@code org.opencastproject.storage.dir}). Only used to derive defaults:
   * {@code <storage-dir>/archive} for the asset manager.
   */
  Optional<Path> storageDir();

  /**
   * Root directory of the local asset manager ({@code org.opencastproject.episode.rootdir}). Defaults to
   * {@code <storage-dir>/archive}.
   */
  Optional<Path> assetManagerRoot();

  /**
   * Further asset manager root directories ({@code org.opencastproject.episode.rootdir.1}, {@code .2}, ...), searched
   * in addition to {@link #assetManagerRoot()}.
   */
  Optional<List<Path>> assetManagerExtraRoots();

  /** Directory the download distribution service writes to ({@code org.opencastproject.download.directory}). */
  Optional<Path> downloadDirectory();

  /** URL prefix under which {@link #downloadDirectory()} is served ({@code org.opencastproject.download.url}). */
  Optional<String> downloadUrl();
}
