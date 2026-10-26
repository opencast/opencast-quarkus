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

import org.opencastproject.workingfilerepository.api.PathMappable;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

/** The fake repository with a file system mapping (the repository shares its disk with the workspace). */
public class FakeMappedWorkingFileRepository extends FakeWorkingFileRepository implements PathMappable {

  private final Path root;

  public FakeMappedWorkingFileRepository(Path root) {
    this.root = root;
  }

  @Override
  public String getPathPrefix() {
    return root.toString();
  }

  @Override
  public String getUrlPrefix() {
    return BASE;
  }

  @Override
  public URI put(String mediaPackageID, String mediaPackageElementID, String filename, InputStream in)
          throws IOException {
    final Path file = root.resolve(MEDIAPACKAGE_PATH_PREFIX.replaceAll("^/|/$", "")).resolve(mediaPackageID)
        .resolve(mediaPackageElementID).resolve(toSafeName(filename));
    Files.createDirectories(file.getParent());
    final byte[] content = in.readAllBytes();
    Files.write(file, content);
    files.put(getURI(mediaPackageID, mediaPackageElementID, filename).toString(), content);
    return getURI(mediaPackageID, mediaPackageElementID, filename);
  }
}
