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

import org.apache.commons.io.FilenameUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 *
 */
public final class AssetPathUtils {

  private static final Logger logger = LoggerFactory.getLogger(AssetPathUtils.class);

  private AssetPathUtils() {
  }

  /**
   * Get the local mount points of the asset manager if they exist.
   *
   * @param config
   *        The shared file system configuration
   * @return Paths to the local asset manager directories, or null if the asset manager is not available locally
   */
  public static List<String> getAssetManagerPath(final SharedFilesystemConfig config) {
    if (config == null) {
      return null;
    }

    final List<String> assetManagerDirs = new ArrayList<>();

    // Main directory, defaults to <storage dir>/archive
    final String assetManagerDir = config.assetManagerRoot().map(Path::toString)
        .or(() -> config.storageDir().map(dir -> new File(dir.toString(), "archive").getAbsolutePath()))
        .orElse(null);
    if (assetManagerDir != null) {
      assetManagerDirs.add(assetManagerDir);
    }
    config.assetManagerExtraRoots().orElse(List.of()).forEach(dir -> assetManagerDirs.add(dir.toString()));

    // Is the asset manager available locally?
    if (assetManagerDir != null && new File(assetManagerDir).isDirectory()) {
      logger.debug("Found local asset manager directory at {}", assetManagerDir);
      return assetManagerDirs;
    }

    return null;
  }

  /**
   * Splits up an asset manager URI and returns a local path instead.
   *
   * @param localPaths
   *          Potential paths to the local asset manager directory
   * @param organizationId
   *          Organization identifier
   * @param uri
   *          URI to the asset
   * @return Local file
   */
  public static File getLocalFile(final List<String> localPaths, final String organizationId, final URI uri) {
    if (localPaths == null
            || organizationId == null
            || !uri.getScheme().startsWith("http")
            || !uri.getPath().startsWith("/assets/assets/")) {
      return null;
    }

    final String[] assetPath = uri.getPath().split("/");
    // /assets/assets/{mediaPackageID}/{mediaPackageElementID}/{version}/{filenameIgnore}
    if (assetPath.length != 7) {
      return null;
    }

    final String mediaPackageID = assetPath[3];
    final String mediaPackageElementID = assetPath[4];
    final String version = assetPath[5];
    final String filename = mediaPackageElementID + '.' + FilenameUtils.getExtension(assetPath[6]);
    // Check under which path the mediapackage exists
    String localPath = null;
    for (String path : localPaths) {
      Path dirPath = Path.of(path, organizationId, mediaPackageID);
      if (Files.exists(dirPath) && Files.isDirectory(dirPath)) {
        localPath = path;
      }
    }
    // if remote asset stores are used, localPath could be null (i.e. all snapshots live remotely)
    if (localPath == null) {
      logger.debug("Local snapshot for {} not available.", uri);
      return null;
    }
    final File file = Paths.get(localPath, organizationId, mediaPackageID, version, filename).toFile();
    if (file.isFile()) {
      logger.debug("Converted {} to local file at {}", uri, file);
      return file;
    }
    logger.debug("Local file for {} not available. {} does not exist.", uri, file);
    return null;
  }

}
