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

import static org.opencastproject.util.IoSupport.locked;
import static org.opencastproject.util.RequireUtil.notNull;
import static org.opencastproject.util.data.Either.left;
import static org.opencastproject.util.data.Either.right;
import static org.opencastproject.util.data.Prelude.sleep;
import static org.opencastproject.util.data.functions.Misc.chuck;

import org.opencastproject.assetmanager.util.AssetPathUtils;
import org.opencastproject.assetmanager.util.DistributionPathUtils;
import org.opencastproject.assetmanager.util.SharedFilesystemConfig;
import org.opencastproject.cleanup.RecursiveDirectoryCleaner;
import org.opencastproject.mediapackage.identifier.Id;
import org.opencastproject.security.api.SecurityService;
import org.opencastproject.storage.StorageUsage;
import org.opencastproject.util.FileSupport;
import org.opencastproject.util.IoSupport;
import org.opencastproject.util.NotFoundException;
import org.opencastproject.util.data.Either;
import org.opencastproject.workingfilerepository.api.PathMappable;
import org.opencastproject.workingfilerepository.api.WorkingFileRepository;
import org.opencastproject.workspace.api.Workspace;

import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.io.input.TeeInputStream;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Function;

import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/**
 * Implements a simple cache for remote URIs. Delegates methods to {@link WorkingFileRepository} wherever possible.
 * <p>
 * Note that if you are running the workspace on the same machine as the
 * singleton working file repository, you can save a lot of space if you
 * configure both root directories onto the same volume (that is, if your file
 * system supports hard links).
 *
 * TODO Implement cache invalidation using the caching headers, if provided, from the remote server.
 */
@ApplicationScoped
public class WorkspaceImpl implements Workspace, StorageUsage {
  /** The logging facility */
  private static final Logger logger = LoggerFactory.getLogger(WorkspaceImpl.class);

  /** HTTP status codes used by the download protocol. */
  private static final int SC_OK = 200;
  private static final int SC_ACCEPTED = 202;
  private static final int SC_NOT_MODIFIED = 304;
  private static final int SC_NOT_FOUND = 404;

  /** Unknown file name string */
  private static final String UNKNOWN_FILENAME = "unknown";

  private final Object lock = new Object();

  /** The workspace root directory */
  private String wsRoot = null;

  /** If true, hardlinking can be done between working file repository and workspace */
  private boolean linkingEnabled = false;

  private final WorkspaceConfig config;

  private final SharedFilesystemConfig sharedFilesystemConfig;

  private final WorkspaceHttpClient httpClient;

  private final SecurityService securityService;

  /** The working file repository */
  private final WorkingFileRepository wfr;

  /** The path mappable */
  private PathMappable pathMappable = null;

  private CopyOnWriteArraySet<String> staticCollections = new CopyOnWriteArraySet<String>();

  /** the asset manager directory if locally available */
  private List<String> assetManagerPaths = null;

  /** the download url and directory if locally available */
  private String downloadUrl = null;
  private String downloadPath = null;


  /**
   * Creates a workspace implementation.
   * <p>
   * Note that if you are running the workspace on the same machine as the singleton working file repository, you can
   * save a lot of space if you configure both root directories onto the same volume (that is, if your file system
   * supports hard links).
   */
  @Inject
  public WorkspaceImpl(WorkspaceConfig config, SharedFilesystemConfig sharedFilesystemConfig,
          WorkingFileRepository wfr, WorkspaceHttpClient httpClient, SecurityService securityService) {
    this.config = config;
    this.sharedFilesystemConfig = sharedFilesystemConfig;
    this.wfr = wfr;
    this.httpClient = httpClient;
    this.securityService = securityService;
    if (wfr instanceof PathMappable) {
      this.pathMappable = (PathMappable) wfr;
    }
  }

  /** CDI proxy constructor. */
  protected WorkspaceImpl() {
    this(null, null, null, null, null);
  }

  /** The reference activated the service immediately (OSGi {@code immediate = true}); so do we. */
  void onStart(@Observes StartupEvent event) {
    logger.debug("Workspace started at {}", wsRoot);
  }

  /** Service activation: set up the root directory, probe hard linking, read the shortcut configuration. */
  @PostConstruct
  public void activate() {
    if (pathMappable != null) {
      logger.info("Mapping workspace to working file repository using {}", pathMappable.getPathPrefix());
    }
    if (this.wsRoot == null) {
      if (config.rootDir().isPresent()) {
        this.wsRoot = config.rootDir().get().toString();
        logger.info("CONFIG opencast.workspace.root-dir: {}", this.wsRoot);
      } else if (sharedFilesystemConfig.storageDir().isPresent()) {
        // create rootDir by adding "workspace" to the default data directory
        this.wsRoot = sharedFilesystemConfig.storageDir().get().resolve("workspace").toString();
        logger.warn("CONFIG opencast.workspace.root-dir is missing: falling back to {}", this.wsRoot);
      } else {
        throw new IllegalStateException("Configuration 'opencast.workspace.root-dir' is missing");
      }
    }

    // Create the root directory
    File f = new File(this.wsRoot);
    if (!f.exists()) {
      try {
        FileUtils.forceMkdir(f);
      } catch (Exception e) {
        throw new IllegalStateException("Could not create workspace directory.", e);
      }
    }

    // Test whether hard linking between working file repository and workspace is possible
    if (pathMappable != null) {
      String wfrRoot = pathMappable.getPathPrefix();
      File srcFile = new File(wfrRoot, ".linktest");
      try {
        FileUtils.touch(srcFile);
      } catch (IOException e) {
        throw new IllegalStateException("The working file repository seems read-only", e);
      }

      // Create a unique target file
      File targetFile;
      try {
        targetFile = File.createTempFile(".linktest.", ".tmp", new File(wsRoot));
        targetFile.delete();
      } catch (IOException e) {
        throw new IllegalStateException("The workspace seems read-only", e);
      }

      // Test hard linking
      linkingEnabled = FileSupport.supportsLinking(srcFile, targetFile);

      // Clean up
      FileUtils.deleteQuietly(targetFile);

      if (linkingEnabled) {
        logger.info("Hard links between the working file repository and the workspace enabled");
      } else {
        logger.warn("Hard links between the working file repository and the workspace are not possible");
        logger.warn("This will increase the overall amount of disk space used");
      }
    }

    // Initialize the list of static collections
    // TODO MH-12440 replace with a different mechanism that doesn't hardcode collection names
    staticCollections.add("archive");
    staticCollections.add("captions");
    staticCollections.add("composer");
    staticCollections.add("composite");
    staticCollections.add("coverimage");
    staticCollections.add("executor");
    staticCollections.add("inbox");
    staticCollections.add("ocrtext");
    staticCollections.add("subtitles");
    staticCollections.add("uploaded");
    staticCollections.add("videoeditor");
    staticCollections.add("videosegments");
    staticCollections.add("waveform");

    // Check if we can read from the asset manager locally to avoid downloading files via HTTP
    assetManagerPaths = AssetPathUtils.getAssetManagerPath(sharedFilesystemConfig);

    // Check if we can read published files locally to avoid downloading files via HTTP
    downloadUrl = DistributionPathUtils.getDownloadUrl(sharedFilesystemConfig);
    downloadPath = DistributionPathUtils.getDownloadPath(sharedFilesystemConfig);
  }

  /**
   * Returns the filename translated into a version that can safely be used as part of a file system path.
   *
   * The method shortens both the base file name and the extension to a maximum of 255 characters each,
   * and replaces unsafe characters with &lt;doce&gt;_&lt;/doce&gt;.
   *
   * @param fileName
   *          The file name
   * @return the safe version
   */
  @Override
  public String toSafeName(String fileName) {
    return wfr.toSafeName(fileName);
  }

  @Override
  public File get(final URI uri) throws NotFoundException, IOException {
    return get(uri, false);
  }

  @Override
  public File get(final URI uri, final boolean uniqueFilename) throws NotFoundException, IOException {
    File inWs = toWorkspaceFile(uri);

    if (uniqueFilename) {
      inWs = new File(FilenameUtils.removeExtension(inWs.getAbsolutePath()) + '-' + UUID.randomUUID() + '.'
              + FilenameUtils.getExtension(inWs.getName()));
      logger.debug("Created unique filename: {}", inWs);
    }

    if (pathMappable != null && StringUtils.isNotBlank(pathMappable.getPathPrefix())
            && StringUtils.isNotBlank(pathMappable.getUrlPrefix())) {
      if (uri.toString().startsWith(pathMappable.getUrlPrefix())) {
        final String localPath = uri.toString().substring(pathMappable.getUrlPrefix().length());
        final File wfrCopy = workingFileRepositoryFile(localPath);
        // does the file exist and is it up to date?
        logger.trace("Looking up {} at {}", uri.toString(), wfrCopy.getAbsolutePath());
        if (wfrCopy.isFile()) {
          final long workspaceFileLastModified = inWs.isFile() ? inWs.lastModified() : 0L;
          // if the file exists in the workspace, but is older than the wfr copy, replace it
          if (workspaceFileLastModified < wfrCopy.lastModified()) {
            logger.debug("Replacing {} with an updated version from the file repository", inWs.getAbsolutePath());
//            locked(inWs, copyOrLink(wfrCopy));
            locked(inWs, f -> {
              copyOrLink(wfrCopy, f).run();
              return null;
            });
          } else {
            logger.debug("{} is up to date", inWs);
          }
          logger.debug("Getting {} directly from working file repository root at {}", uri, inWs);
          return new File(inWs.getAbsolutePath());
        } else {
          logger.warn("The working file repository and workspace paths don't match. Looking up {} at {} failed",
                  uri.toString(), wfrCopy.getAbsolutePath());
        }
      }
    }

    // Check if we can get the files directly from the asset manager
    final File asset = AssetPathUtils.getLocalFile(assetManagerPaths, securityService.getOrganization().getId(), uri);
    if (asset != null) {
      logger.debug("Copy local file {} from asset manager to workspace", asset);
      Files.copy(asset.toPath(), inWs.toPath(), StandardCopyOption.REPLACE_EXISTING);
      return new File(inWs.getAbsolutePath());
    }

    // do HTTP transfer
    return locked(inWs, downloadIfNecessary(uri));
  }

  @Override
  public InputStream read(final URI uri) throws NotFoundException, IOException {

    // Check if we can get the file from the working file repository directly
    if (pathMappable != null) {
      if (uri.toString().startsWith(pathMappable.getUrlPrefix())) {
        final String localPath = uri.toString().substring(pathMappable.getUrlPrefix().length());
        final File wfrCopy = workingFileRepositoryFile(localPath);
        // does the file exist?
        logger.trace("Looking up {} at {} for read", uri, wfrCopy);
        if (wfrCopy.isFile()) {
          logger.debug("Getting {} directly from working file repository root at {} for read", uri, wfrCopy);
          return new FileInputStream(wfrCopy);
        }
        logger.warn("The working file repository URI and paths don't match. Looking up {} at {} failed", uri, wfrCopy);
      }
    }

    // Check if we can get the files directly from the asset manager
    final File asset = AssetPathUtils.getLocalFile(assetManagerPaths, securityService.getOrganization().getId(), uri);
    if (asset != null) {
      return new FileInputStream(asset);
    }

    // Check if we can get the files directly from the distribution download directory
    final File publishedFile = DistributionPathUtils.getLocalFile(
        downloadPath, downloadUrl, securityService.getOrganization().getId(), uri);
    if (publishedFile != null) {
      return new FileInputStream(publishedFile);
    }

    // fall back to get() which should download the file into local workspace if necessary
    return new DeleteOnCloseFileInputStream(get(uri, true));
  }

  /** Copy or link <code>src</code> to <code>dst</code>. */
  private Runnable copyOrLink(File src, File dst) {
    return () -> {
      try {
        if (linkingEnabled) {
          FileUtils.deleteQuietly(dst);
          FileSupport.link(src, dst);
        } else {
          FileSupport.copy(src, dst);
        }
      } catch (Exception e) {
        chuck(e);
      }
    };
  }

  /**
   * Handle the HTTP response.
   *
   * @return either a token to initiate a follow-up request or a file or none if the requested URI cannot be found
   * @throws IOException
   *           in case of any IO related issues
   */
  private Either<String, Optional<File>> handleDownloadResponse(WorkspaceHttpClient.Response response, URI src,
          File dst) throws IOException {
    final String url = src.toString();
    final int status = response.status();
    switch (status) {
      case SC_NOT_FOUND:
        return right(Optional.empty());
      case SC_NOT_MODIFIED:
        logger.debug("{} has not been modified.", url);
        return right(Optional.of(dst));
      case SC_ACCEPTED:
        logger.debug("{} is not ready, try again later.", url);
        return left(response.header("token").orElseThrow(
            () -> new IOException("Received 202 without a token from " + url)));
      case SC_OK:
        logger.debug("Downloading {} to {}", url, dst.getAbsolutePath());
        return right(Optional.of(downloadTo(response, dst)));
      default:
        logger.warn("Received unexpected response status {} while trying to download from {}", status, url);
        FileUtils.deleteQuietly(dst);
        return right(Optional.empty());
    }
  }

  /** Create the request URI, with the optional extra query parameters, and the request headers. */
  private static URI withParams(final URI src, final Map<String, String> params) throws IOException {
    if (params.isEmpty()) {
      return src;
    }
    // replace existing parameters of the same name, keep the others
    final StringBuilder query = new StringBuilder();
    final String rawQuery = src.getRawQuery();
    if (rawQuery != null) {
      for (String pair : rawQuery.split("&")) {
        final String name = pair.contains("=") ? pair.substring(0, pair.indexOf('=')) : pair;
        if (!params.containsKey(name)) {
          query.append(pair).append('&');
        }
      }
    }
    params.forEach((key, value) -> query.append(key).append('=')
        .append(URLEncoder.encode(value, StandardCharsets.UTF_8)).append('&'));
    query.setLength(query.length() - 1);
    final String base = src.toString();
    final int queryStart = base.indexOf('?');
    final int fragmentStart = base.indexOf('#');
    final String withoutQuery = queryStart >= 0 ? base.substring(0, queryStart)
        : fragmentStart >= 0 ? base.substring(0, fragmentStart) : base;
    final String fragment = fragmentStart >= 0 ? base.substring(fragmentStart) : "";
    try {
      return new URI(withoutQuery + '?' + query + fragment);
    } catch (URISyntaxException e) {
      throw new IOException(e);
    }
  }

  /** The conditional request header if the destination file already exists. */
  private Map<String, String> requestHeaders(final File dst) throws IOException {
    final Map<String, String> headers = new HashMap<>();
    if (dst.isFile() && dst.length() > 0) {
      headers.put("If-None-Match", md5(dst));
    }
    return headers;
  }

  /**
   * Download content of <code>uri</code> to file <code>dst</code> only if necessary, i.e. either the file does not yet
   * exist in the workspace or a newer version is available at <code>uri</code>.
   *
   * @return the file
   */
  private File downloadIfNecessary(final URI src, final File dst) throws IOException, NotFoundException {
    URI requestUri = src;
    while (true) {
      // run the http request and handle its response
      try {
        final Either<String, Optional<File>> result;
        try (WorkspaceHttpClient.Response response = httpClient.execute("GET", requestUri, requestHeaders(dst))) {
          result = handleDownloadResponse(response, src, dst);
        }
        for (Optional<File> ff : result.right()) {
          if (ff.isPresent()) {
            return ff.get();
          }
          FileUtils.deleteQuietly(dst);
          // none
          throw new NotFoundException();
        }
        // left: file will be ready later
        for (String token : result.left()) {
          requestUri = withParams(src, Collections.singletonMap("token", token));
          sleep(config.downloadRetryInterval().toMillis());
        }
      } catch (IOException e) {
        FileUtils.deleteQuietly(dst);
        throw new NotFoundException(String.format("Could not copy %s to %s", src, dst.getAbsolutePath()), e);
      }
    }
  }

  /**
   * {@link #downloadIfNecessary(java.net.URI, java.io.File)} as a function.
   * <code>src_uri -&gt; dst_file -&gt; dst_file</code>
   */
  private Function<File, File> downloadIfNecessary(final URI src) {
    return dst -> {
      try {
        return downloadIfNecessary(src, dst);
      } catch (Exception e) {
        return chuck(e);
      }
    };
  }

  /**
   * Download content of an HTTP response to a file.
   *
   * @return the destination file
   */
  private static File downloadTo(final WorkspaceHttpClient.Response response, final File dst) throws IOException {
    // ignore return value
    dst.createNewFile();
    try (InputStream in = response.body()) {
      try (OutputStream out = new FileOutputStream(dst)) {
        IOUtils.copyLarge(in, out);
      }
    }
    return dst;
  }

  /**
   * Returns the md5 of a file
   *
   * @param file
   *          the source file
   * @return the md5 hash
   * @throws IOException
   *           if the file cannot be accessed
   * @throws IllegalArgumentException
   *           if <code>file</code> is <code>null</code>
   * @throws IllegalStateException
   *           if <code>file</code> does not exist or is not a regular file
   */
  protected String md5(File file) throws IOException, IllegalArgumentException, IllegalStateException {
    if (file == null) {
      throw new IllegalArgumentException("File must not be null");
    }
    if (!file.isFile()) {
      throw new IllegalArgumentException("File " + file.getAbsolutePath() + " can not be read");
    }

    try (InputStream in = new FileInputStream(file)) {
      return DigestUtils.md5Hex(in);
    }
  }

  @Override
  public void delete(URI uri) throws NotFoundException, IOException {

    String uriPath = uri.toString();
    String[] uriElements = uriPath.split("/");
    String collectionId = null;
    boolean isMediaPackage = false;

    logger.trace("delete {}", uriPath);

    if (uriPath.startsWith(wfr.getBaseUri().toString())) {
      if (uriPath.indexOf(WorkingFileRepository.COLLECTION_PATH_PREFIX) > 0) {
        if (uriElements.length > 2) {
          collectionId = uriElements[uriElements.length - 2];
          String filename = uriElements[uriElements.length - 1];
          wfr.deleteFromCollection(collectionId, filename);
        }
      } else if (uriPath.indexOf(WorkingFileRepository.MEDIAPACKAGE_PATH_PREFIX) > 0) {
        isMediaPackage = true;
        if (uriElements.length >= 3) {
          String mediaPackageId = uriElements[uriElements.length - 3];
          String elementId = uriElements[uriElements.length - 2];
          wfr.delete(mediaPackageId, elementId);
        }
      }
    }

    // Remove the file and optionally its parent directory if empty
    File f = toWorkspaceFile(uri);
    if (f.isFile()) {
      synchronized (lock) {
        File mpElementDir = f.getParentFile();
        FileUtils.forceDelete(f);

        // Remove containing folder if a mediapackage element or a not a static collection
        if (isMediaPackage || !isStaticCollection(collectionId)) {
          FileSupport.delete(mpElementDir);
        }

        // Also delete mediapackage itself when empty
        if (isMediaPackage) {
          FileSupport.delete(mpElementDir.getParentFile());
        }
      }
    }

    // wait for WFR
    waitForResource(uri, SC_NOT_FOUND, "File %s does not disappear in WFR");
  }

  @Override
  public void delete(String mediaPackageID, String mediaPackageElementID) throws NotFoundException, IOException {
    // delete locally
    final File f = workspaceFile(WorkingFileRepository.MEDIAPACKAGE_PATH_PREFIX, mediaPackageID, mediaPackageElementID);
    FileUtils.deleteQuietly(f);
    FileSupport.delete(f.getParentFile());
    // delete in WFR
    wfr.delete(mediaPackageID, mediaPackageElementID);
    // todo check in WFR
  }

  @Override
  public URI put(String mediaPackageID, String mediaPackageElementID, String fileName, InputStream in)
          throws IOException {
    String safeFileName = toSafeName(fileName);
    final URI uri = wfr.getURI(mediaPackageID, mediaPackageElementID, fileName);
    notNull(in, "in");

    // Determine the target location in the workspace
    File workspaceFile = null;
    synchronized (lock) {
      workspaceFile = toWorkspaceFile(uri);
      FileUtils.touch(workspaceFile);
    }

    // Try hard linking first and fall back to tee-ing to both the working file repository and the workspace
    if (linkingEnabled) {
      // The WFR stores an md5 hash along with the file, so we need to use the API and not try to write (link) the file
      // there ourselves
      wfr.put(mediaPackageID, mediaPackageElementID, fileName, in);
      File workingFileRepoDirectory = workingFileRepositoryFile(WorkingFileRepository.MEDIAPACKAGE_PATH_PREFIX,
              mediaPackageID, mediaPackageElementID);
      File workingFileRepoCopy = new File(workingFileRepoDirectory, safeFileName);
      FileSupport.link(workingFileRepoCopy, workspaceFile, true);
    } else {
      try (FileOutputStream out = new FileOutputStream(workspaceFile)) {
        try (InputStream tee = new TeeInputStream(in, out, true)) {
          wfr.put(mediaPackageID, mediaPackageElementID, fileName, tee);
        }
      }
    }
    // wait until the file appears on the WFR node
    waitForResource(uri, SC_OK, "File %s does not appear in WFR");
    return uri;
  }

  @Override
  public URI putInCollection(String collectionId, String fileName, InputStream in) throws IOException {
    String safeFileName = toSafeName(fileName);
    URI uri = wfr.getCollectionURI(collectionId, fileName);

    // Determine the target location in the workspace
    InputStream tee = null;
    File tempFile = null;
    FileOutputStream out = null;
    try {
      synchronized (lock) {
        tempFile = toWorkspaceFile(uri);
        FileUtils.touch(tempFile);
        out = new FileOutputStream(tempFile);
      }

      // Try hard linking first and fall back to tee-ing to both the working file repository and the workspace
      if (linkingEnabled) {
        tee = in;
        wfr.putInCollection(collectionId, fileName, tee);
        FileUtils.forceMkdir(tempFile.getParentFile());
        File workingFileRepoDirectory = workingFileRepositoryFile(WorkingFileRepository.COLLECTION_PATH_PREFIX,
                collectionId);
        File workingFileRepoCopy = new File(workingFileRepoDirectory, safeFileName);
        FileSupport.link(workingFileRepoCopy, tempFile, true);
      } else {
        tee = new TeeInputStream(in, out, true);
        wfr.putInCollection(collectionId, fileName, tee);
      }
    } catch (IOException e) {
      FileUtils.deleteQuietly(tempFile);
      throw e;
    } finally {
      IoSupport.closeQuietly(tee);
      IoSupport.closeQuietly(out);
    }
    waitForResource(uri, SC_OK, "File %s does not appear in WFR");
    return uri;
  }

  @Override
  public URI getURI(String mediaPackageID, String mediaPackageElementID) {
    return wfr.getURI(mediaPackageID, mediaPackageElementID);
  }

  @Override
  public URI getCollectionURI(String collectionID, String fileName) {
    return wfr.getCollectionURI(collectionID, fileName);
  }

  @Override
  public URI moveTo(URI collectionURI, String toMediaPackage, String toMediaPackageElement, String toFileName)
          throws NotFoundException, IOException {
    String path = collectionURI.toString();
    String filename = FilenameUtils.getName(path);
    String collection = getCollection(collectionURI);
    logger.debug("Moving {} from {} to {}/{}", filename, collection, toMediaPackage, toMediaPackageElement);
    // move locally
    File original = toWorkspaceFile(collectionURI);
    if (original.isFile()) {
      URI copyURI = wfr.getURI(toMediaPackage, toMediaPackageElement, toFileName);
      File copy = toWorkspaceFile(copyURI);
      FileUtils.forceMkdir(copy.getParentFile());
      FileUtils.deleteQuietly(copy);
      FileUtils.moveFile(original, copy);
      if (!isStaticCollection(collection)) {
        FileSupport.delete(original.getParentFile());
      }
    }
    // move in WFR
    final URI wfrUri = wfr.moveTo(collection, filename, toMediaPackage, toMediaPackageElement, toFileName);
    // wait for WFR
    waitForResource(wfrUri, SC_OK, "File %s does not appear in WFR");
    return wfrUri;
  }

  @Override
  public URI[] getCollectionContents(String collectionId) throws NotFoundException {
    return wfr.getCollectionContents(collectionId);
  }

  private void deleteFromCollection(String collectionId, String fileName, boolean removeCollection)
          throws NotFoundException, IOException {
    // local delete
    final File f = workspaceFile(WorkingFileRepository.COLLECTION_PATH_PREFIX, collectionId, toSafeName(fileName));
    FileUtils.deleteQuietly(f);
    if (removeCollection) {
      FileSupport.delete(f.getParentFile());
    }
    // delete in WFR
    try {
      wfr.deleteFromCollection(collectionId, fileName, removeCollection);
    } catch (IllegalArgumentException e) {
      throw new NotFoundException(e);
    }
    // wait for WFR
    waitForResource(wfr.getCollectionURI(collectionId, fileName), SC_NOT_FOUND, "File %s does not disappear in WFR");
  }

  @Override
  public void deleteFromCollection(String collectionId, String fileName) throws NotFoundException, IOException {
    deleteFromCollection(collectionId, fileName, false);
  }

  /**
   * Transforms a URI into a workspace File. If the file comes from the working file repository, the path in the
   * workspace mirrors that of the repository. If the file comes from another source, directories are created for each
   * segment of the URL. Sub-directories may be created as needed.
   *
   * @param uri
   *          the uri
   * @return the local file representation
   */
  File toWorkspaceFile(URI uri) {
    // MH-11497: Fix for compatibility with stream security: the query parameters are deleted.
    // TODO Refactor this class to use the URI class and methods instead of String for handling URIs
    String uriString = uri.toString();
    final int queryStart = uriString.indexOf('?');
    if (queryStart >= 0) {
      final int fragmentStart = uriString.indexOf('#', queryStart);
      uriString = uriString.substring(0, queryStart) + (fragmentStart >= 0 ? uriString.substring(fragmentStart) : "");
    }
    String wfrPrefix = wfr.getBaseUri().toString();
    String serverPath = FilenameUtils.getPath(uriString);
    if (uriString.startsWith(wfrPrefix)) {
      serverPath = serverPath.substring(wfrPrefix.length());
    } else {
      serverPath = serverPath.replaceAll(":/*", "_");
    }
    String wsDirectoryPath = Paths.get(wsRoot, serverPath).toString();
    File wsDirectory = new File(wsDirectoryPath);
    wsDirectory.mkdirs();

    String safeFileName = toSafeName(FilenameUtils.getName(uriString));
    if (StringUtils.isBlank(safeFileName)) {
      safeFileName = UNKNOWN_FILENAME;
    }
    return new File(wsDirectory, safeFileName);
  }

  /** Return a file object pointing into the workspace. */
  private File workspaceFile(String... path) {
    return Paths.get(wsRoot, path).toFile();
  }

  /** Return a file object pointing into the working file repository. */
  private File workingFileRepositoryFile(String... path) {
    return Paths.get(pathMappable.getPathPrefix(), path).toFile();
  }

  /**
   * Returns the working file repository collection.
   * <p>
   *
   * <pre>
   * http://localhost:8080/files/collection/&lt;collection&gt;/ -> &lt;collection&gt;
   * </pre>
   *
   * @param uri
   *          the working file repository collection uri
   * @return the collection name
   */
  private String getCollection(URI uri) {
    String path = uri.toString();
    if (path.indexOf(WorkingFileRepository.COLLECTION_PATH_PREFIX) < 0) {
      throw new IllegalArgumentException(uri + " must point to a working file repository collection");
    }

    String collection = FilenameUtils.getPath(path);
    if (collection.endsWith("/")) {
      collection = collection.substring(0, collection.length() - 1);
    }
    collection = collection.substring(collection.lastIndexOf("/"));
    collection = collection.substring(collection.lastIndexOf("/") + 1, collection.length());
    return collection;
  }

  private boolean isStaticCollection(String collection) {
    return staticCollections.contains(collection);
  }

  @Override
  public Optional<Long> getTotalSpace() {
    return Optional.of(new File(wsRoot).getTotalSpace());
  }

  @Override
  public Optional<Long> getUsableSpace() {
    return Optional.of(new File(wsRoot).getUsableSpace());
  }

  @Override
  public Optional<Long> getUsedSpace() {
    return Optional.of(FileUtils.sizeOfDirectory(new File(wsRoot)));
  }

  @Override
  public URI getBaseUri() {
    return wfr.getBaseUri();
  }

  private static final long TIMEOUT = 2L * 60L * 1000L;
  private static final long INTERVAL = 1000L;

  /** Poll the resource with HEAD until it has the expected status or the timeout is over. */
  private void waitForResource(final URI uri, final int expectedStatus, final String errorMsg) throws IOException {
    if (!config.waitForResource()) {
      return;
    }
    long now = 0L;
    int status;
    while (true) {
      try (WorkspaceHttpClient.Response response = httpClient.execute("HEAD", uri, Collections.emptyMap())) {
        status = response.status();
      }
      if (status == expectedStatus || now >= TIMEOUT) {
        break;
      }
      if (!sleep(INTERVAL)) {
        throw new IOException("Interrupted");
      }
      now += INTERVAL;
    }
    if (!Objects.equals(status, expectedStatus)) {
      final String msg = String.format(errorMsg, uri.toString());
      logger.warn(msg);
      throw new IOException(msg);
    }
  }

  @Override
  public void cleanup(final int maxAgeInSeconds) {
    // Cancel cleanup if we do not have a valid setting for the maximum file age
    if (maxAgeInSeconds < 0) {
      logger.debug("Canceling cleanup of workspace due to maxAge ({}) <= 0", maxAgeInSeconds);
      return;
    }

    // Warn if time is very short since this operation is dangerous and *should* only be a fallback for if stuff
    // remained in the workspace due to some errors. If we have a very short maxAge, we may delete file which are
    // currently being processed. The warn value is 2 days:
    if (maxAgeInSeconds < 60 * 60 * 24 * 2) {
      logger.warn("The max age for the workspace cleaner is dangerously low. Please consider increasing the value to "
              + "avoid deleting data in use by running workflows.");
    }

    // Clean workspace root directly
    RecursiveDirectoryCleaner.cleanDirectory(Paths.get(wsRoot), Duration.ofSeconds(maxAgeInSeconds));
  }

  @Override
  public void cleanup(Id mediaPackageId) throws IOException {
    cleanup(mediaPackageId, false);
  }

  @Override
  public void cleanup(Id mediaPackageId, boolean filesOnly) throws IOException {
    final File mediaPackageDir = workspaceFile(
        WorkingFileRepository.MEDIAPACKAGE_PATH_PREFIX, mediaPackageId.toString());

    if (filesOnly) {
      logger.debug("Clean workspace media package directory {} (files only)", mediaPackageDir);
      FileSupport.delete(mediaPackageDir, FileSupport.DELETE_FILES);
    }
    else {
      logger.debug("Clean workspace media package directory {}", mediaPackageDir);
      FileUtils.deleteDirectory(mediaPackageDir);
    }
  }

  @Override
  public String rootDirectory() {
    return wsRoot;
  }

  private class DeleteOnCloseFileInputStream extends FileInputStream {
    private File file;

    DeleteOnCloseFileInputStream(File file) throws FileNotFoundException {
      super(file);
      this.file = file;
    }

    public void close() throws IOException {
      try {
        super.close();
      } finally {
        if (file != null) {
          logger.debug("Cleaning up {}", file);
          file.delete();
          file = null;
        }
      }
    }
  }

  @Override
  public String getStorageName() {
    return "Workspace";
  }
}
