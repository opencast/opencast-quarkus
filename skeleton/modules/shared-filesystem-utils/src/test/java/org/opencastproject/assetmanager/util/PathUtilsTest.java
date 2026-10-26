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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

public class PathUtilsTest {

  @TempDir
  Path tmp;

  private static SharedFilesystemConfig config(Path storage, Path assets, List<Path> extra, Path download, String url) {
    return new SharedFilesystemConfig() {
      @Override public Optional<Path> storageDir() {
        return Optional.ofNullable(storage);
      }
      @Override public Optional<Path> assetManagerRoot() {
        return Optional.ofNullable(assets);
      }
      @Override public Optional<List<Path>> assetManagerExtraRoots() {
        return Optional.of(extra);
      }
      @Override public Optional<Path> downloadDirectory() {
        return Optional.ofNullable(download);
      }
      @Override public Optional<String> downloadUrl() {
        return Optional.ofNullable(url);
      }
    };
  }

  @Test
  public void assetManagerPathDefaultsToStorageArchive() throws IOException {
    Files.createDirectories(tmp.resolve("archive"));
    List<String> paths = AssetPathUtils.getAssetManagerPath(config(tmp, null, List.of(), null, null));
    assertEquals(List.of(new File(tmp.toString(), "archive").getAbsolutePath()), paths);
  }

  @Test
  public void assetManagerPathNotLocal() {
    assertNull(AssetPathUtils.getAssetManagerPath(config(tmp, null, List.of(), null, null)));
    assertNull(AssetPathUtils.getAssetManagerPath(config(null, null, List.of(), null, null)));
    assertNull(AssetPathUtils.getAssetManagerPath(null));
  }

  @Test
  public void assetManagerPathKeepsExtraRoots() throws IOException {
    Path root = Files.createDirectories(tmp.resolve("a"));
    Path extra = tmp.resolve("b");
    List<String> paths = AssetPathUtils.getAssetManagerPath(config(null, root, List.of(extra), null, null));
    assertEquals(List.of(root.toString(), extra.toString()), paths);
  }

  @Test
  public void localAssetFile() throws IOException {
    Path file = tmp.resolve("org1/mp1/3/el1.mp4");
    Files.createDirectories(file.getParent());
    Files.writeString(file, "x");
    List<String> roots = List.of(tmp.toString());
    File found = AssetPathUtils.getLocalFile(roots, "org1", URI.create("http://host/assets/assets/mp1/el1/3/name.mp4"));
    assertNotNull(found);
    assertEquals(file.toFile(), found);
    // missing version, wrong path layout, other scheme, no local roots
    assertNull(AssetPathUtils.getLocalFile(roots, "org1", URI.create("http://host/assets/assets/mp1/el1/4/name.mp4")));
    assertNull(AssetPathUtils.getLocalFile(roots, "org1", URI.create("http://host/files/mp1/el1/3/name.mp4")));
    assertNull(AssetPathUtils.getLocalFile(null, "org1", URI.create("http://host/assets/assets/mp1/el1/3/n.mp4")));
  }

  @Test
  public void distributionFile() throws IOException {
    Path file = tmp.resolve("org1/engage/mp1/el1/video.mp4");
    Files.createDirectories(file.getParent());
    Files.writeString(file, "x");
    SharedFilesystemConfig config = config(null, null, List.of(), tmp, " http://dl/static/ ");
    assertEquals(tmp.toString(), DistributionPathUtils.getDownloadPath(config));
    String url = DistributionPathUtils.getDownloadUrl(config);
    assertEquals("http://dl/static/", url);
    File found = DistributionPathUtils.getLocalFile(tmp.toString(), url, "org1",
        URI.create("http://dl/static/org1/engage/mp1/el1/video.mp4"));
    assertEquals(file.toFile(), found);
    assertNull(DistributionPathUtils.getLocalFile(tmp.toString(), url, "org1", URI.create("http://other/video.mp4")));
    assertNull(DistributionPathUtils.getLocalFile(tmp.toString(), null, "org1", URI.create("http://dl/x")));
  }

  @Test
  public void distributionNotLocal() {
    assertNull(DistributionPathUtils.getDownloadPath(config(null, null, List.of(), tmp.resolve("none"), null)));
    assertNull(DistributionPathUtils.getDownloadUrl(config(null, null, List.of(), null, "  ")));
  }
}
