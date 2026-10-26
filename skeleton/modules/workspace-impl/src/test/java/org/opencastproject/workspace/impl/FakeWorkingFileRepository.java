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

import org.opencastproject.util.NotFoundException;
import org.opencastproject.workingfilerepository.api.WorkingFileRepository;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Minimal in-memory {@link WorkingFileRepository} standing in for the real one (not ported yet). */
public class FakeWorkingFileRepository implements WorkingFileRepository {

  public static final String BASE = "http://localhost:8080/files";

  /** URI string to content. */
  public final Map<String, byte[]> files = new ConcurrentHashMap<>();

  @Override
  public String getStorageName() {
    return "Fake working file repository";
  }

  @Override
  public Optional<Long> getTotalSpace() {
    return Optional.empty();
  }

  @Override
  public Optional<Long> getUsableSpace() {
    return Optional.empty();
  }

  @Override
  public Optional<Long> getUsedSpace() {
    return Optional.empty();
  }

  @Override
  public URI getBaseUri() {
    return URI.create(BASE);
  }

  @Override
  public URI put(String mediaPackageID, String mediaPackageElementID, String filename, InputStream in)
          throws IOException {
    final URI uri = getURI(mediaPackageID, mediaPackageElementID, filename);
    files.put(uri.toString(), in.readAllBytes());
    return uri;
  }

  @Override
  public InputStream get(String mediaPackageID, String mediaPackageElementID) throws NotFoundException {
    throw new NotFoundException();
  }

  @Override
  public URI getCollectionURI(String collectionID, String fileName) {
    return URI.create(BASE + COLLECTION_PATH_PREFIX + collectionID + "/" + toSafeName(fileName));
  }

  @Override
  public URI getURI(String mediaPackageID, String mediaPackageElementID) {
    return URI.create(BASE + MEDIAPACKAGE_PATH_PREFIX + mediaPackageID + "/" + mediaPackageElementID);
  }

  @Override
  public URI getURI(String mediaPackageID, String mediaPackageElementID, String fileName) {
    return URI.create(getURI(mediaPackageID, mediaPackageElementID) + "/" + toSafeName(fileName));
  }

  @Override
  public String toSafeName(String fileName) {
    return fileName.replaceAll("[^\\w.\\-]", "_");
  }

  @Override
  public boolean delete(String mediaPackageID, String mediaPackageElementID) {
    final String prefix = getURI(mediaPackageID, mediaPackageElementID) + "/";
    return files.keySet().removeIf(k -> k.startsWith(prefix));
  }

  @Override
  public URI putInCollection(String collectionId, String fileName, InputStream in) throws IOException {
    final URI uri = getCollectionURI(collectionId, fileName);
    files.put(uri.toString(), in.readAllBytes());
    return uri;
  }

  @Override
  public URI[] getCollectionContents(String collectionId) {
    final String prefix = BASE + COLLECTION_PATH_PREFIX + collectionId + "/";
    final List<URI> result = new ArrayList<>();
    files.keySet().stream().filter(k -> k.startsWith(prefix)).forEach(k -> result.add(URI.create(k)));
    return result.toArray(new URI[0]);
  }

  @Override
  public boolean deleteFromCollection(String collectionId, String fileName) {
    return files.remove(getCollectionURI(collectionId, fileName).toString()) != null;
  }

  @Override
  public boolean deleteFromCollection(String collectionId, String fileName, boolean removeCollection) {
    return deleteFromCollection(collectionId, fileName);
  }

  @Override
  public URI moveTo(String fromCollection, String fromFileName, String toMediaPackage, String toMediaPackageElement,
          String toFileName) throws NotFoundException {
    final byte[] content = files.remove(getCollectionURI(fromCollection, fromFileName).toString());
    if (content == null) {
      throw new NotFoundException();
    }
    final URI uri = getURI(toMediaPackage, toMediaPackageElement, toFileName);
    files.put(uri.toString(), content);
    return uri;
  }

  @Override
  public String getDiskSpace() {
    return "";
  }

  @Override
  public boolean cleanupOldFilesFromCollection(String collectionId, long days) {
    return false;
  }

  @Override
  public boolean cleanupOldFilesFromMediaPackage(long days) {
    return false;
  }
}
