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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.security.stub.StubSecurityService;
import org.opencastproject.util.NotFoundException;
import org.opencastproject.workingfilerepository.api.WorkingFileRepository;

import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Map;

public class WorkspaceImplTest {

  @TempDir
  Path tmp;

  private Path workspaceRoot() {
    return tmp.resolve("workspace");
  }

  private WorkspaceImpl workspace(WorkingFileRepository repo, ScriptedHttpClient http, boolean waitForResource) {
    final WorkspaceImpl workspace = new WorkspaceImpl(
        TestConfigs.workspace(workspaceRoot(), waitForResource, Duration.ofMillis(1)),
        TestConfigs.shared(null), repo, http, new StubSecurityService("admin"));
    workspace.activate();
    return workspace;
  }

  private WorkspaceImpl workspace(WorkingFileRepository repo) {
    return workspace(repo, new ScriptedHttpClient(), false);
  }

  private static byte[] header() throws IOException {
    try (InputStream in = WorkspaceImplTest.class.getResourceAsStream("/opencast_header.gif")) {
      assertNotNull(in);
      return in.readAllBytes();
    }
  }

  @Test
  public void testLongFilenames() throws Exception {
    final byte[] content = header();
    final ScriptedHttpClient http = new ScriptedHttpClient().respond(200, content, Map.of());
    final WorkspaceImpl workspace = workspace(new FakeWorkingFileRepository(), http, false);

    final File source = new File("target/test-classes/../test-classes/../test-classes/../test-classes"
        + "/../test-classes/../test-classes/../test-classes/../test-classes/../test-classes"
        + "/../test-classes/../test-classes/../test-classes/../test-classes/../test-classes"
        + "/../test-classes/../test-classes/opencast_header.gif");
    final URI uri = URI.create("http://example.org/" + source.toURI().toURL().toString().replace(":", "_"));
    assertTrue(uri.toString().length() > 255);
    assertNotNull(workspace.get(uri));
  }

  // Calls to put() should put the file into the working file repository, but not in the local cache if there's a valid
  // filesystem mapping present
  @Test
  public void testPutCachingWithFilesystemMapping() throws Exception {
    final Path repoRoot = Files.createDirectories(tmp.resolve("repo"));
    final FakeMappedWorkingFileRepository repo = new FakeMappedWorkingFileRepository(repoRoot);
    final WorkspaceImpl workspace = workspace(repo);

    try (InputStream in = getClass().getResourceAsStream("/opencast_header.gif")) {
      workspace.put("foo", "bar", "header.gif", in);
    }
    // the file went to the repository ...
    assertEquals(1, repo.files.size());
    // ... and, hard links being possible on the same volume, is available in the workspace as well
    final File file = Paths.get(workspaceRoot().toString(), WorkingFileRepository.MEDIAPACKAGE_PATH_PREFIX, "foo",
        "bar", "header.gif").toFile();
    assertTrue(file.isFile());
    assertEquals(Files.size(repoRoot.resolve("mediapackage/foo/bar/header.gif")), file.length());
    assertTrue(Files.isSameFile(file.toPath(), repoRoot.resolve("mediapackage/foo/bar/header.gif")),
        "linked, not copied");
  }

  // Calls to put() should put the file into the working file repository and the local cache if there is no valid
  // filesystem mapping present
  @Test
  public void testPutCachingWithoutFilesystemMapping() throws Exception {
    final FakeWorkingFileRepository repo = new FakeWorkingFileRepository();
    final WorkspaceImpl workspace = workspace(repo);

    final byte[] content = header();
    workspace.put("foo", "bar", "header.gif", new java.io.ByteArrayInputStream(content));

    assertArrayEquals(content, repo.files.get(repo.getURI("foo", "bar", "header.gif").toString()));
    final File file = Paths.get(workspaceRoot().toString(), WorkingFileRepository.MEDIAPACKAGE_PATH_PREFIX, "foo",
        "bar", "header.gif").toFile();
    assertTrue(file.exists());
    assertArrayEquals(content, Files.readAllBytes(file.toPath()));
  }

  @Test
  public void testGetWorkspaceFileWithOutPort() throws Exception {
    final WorkspaceImpl workspace = workspace(new FakeWorkingFileRepository() {
      @Override public URI getBaseUri() {
        return URI.create("http://localhost/files");
      }
    });
    final String root = workspaceRoot().toString();

    assertEquals(Paths.get(root, "http_foo.com", "myaccount", "videos", "bar.mov").toFile().getAbsolutePath(),
        workspace.toWorkspaceFile(URI.create("http://foo.com/myaccount/videos/bar.mov")).getAbsolutePath());
    assertEquals(Paths.get(root, "http_foo.com_8080", "myaccount", "videos", "bar.mov").toFile().getAbsolutePath(),
        workspace.toWorkspaceFile(URI.create("http://foo.com:8080/myaccount/videos/bar.mov")).getAbsolutePath());
    assertEquals(Paths.get(root, "collection", "c1", "bar.mov").toFile().getAbsolutePath(),
        workspace.toWorkspaceFile(URI.create("http://localhost/files/collection/c1/bar.mov")).getAbsolutePath());
  }

  @Test
  public void testGetWorkspaceFileWithPort() throws Exception {
    final WorkspaceImpl workspace = workspace(new FakeWorkingFileRepository());
    final String root = workspaceRoot().toString();

    assertEquals(Paths.get(root, "http_foo.com", "myaccount", "videos", "bar.mov").toFile().getAbsolutePath(),
        workspace.toWorkspaceFile(URI.create("http://foo.com/myaccount/videos/bar.mov")).getAbsolutePath());
    assertEquals(Paths.get(root, "http_foo.com_8080", "myaccount", "videos", "bar.mov").toFile().getAbsolutePath(),
        workspace.toWorkspaceFile(URI.create("http://foo.com:8080/myaccount/videos/bar.mov")).getAbsolutePath());
    assertEquals(Paths.get(root, "collection", "c1", "bar.mov").toFile().getAbsolutePath(),
        workspace.toWorkspaceFile(URI.create("http://localhost:8080/files/collection/c1/bar.mov")).getAbsolutePath());
  }

  @Test
  public void testGetNoFilename() throws Exception {
    final File expectedFile = new File(workspaceRoot().toFile(), "http_foo.com/myaccount/videos/unknown");
    FileUtils.write(expectedFile, "asdf", StandardCharsets.UTF_8);

    final ScriptedHttpClient http = new ScriptedHttpClient().respond(200, new byte[0], Map.of());
    final WorkspaceImpl workspace = workspace(new FakeWorkingFileRepository(), http, false);

    final File resultingFile = workspace.get(URI.create("http://foo.com/myaccount/videos/"));
    assertEquals(expectedFile, resultingFile);
  }

  @Test
  public void testCleanup() throws Exception {
    final WorkspaceImpl workspace = workspace(new FakeWorkingFileRepository());
    workspace.cleanup(-1);
    assertEquals(0L, workspace.getUsedSpace().get().longValue());

    final File file = Paths.get(workspaceRoot().toString(), "test", "c1", "bar.mov").toFile();
    FileUtils.write(file, "asdf", StandardCharsets.UTF_8);
    assertEquals(4L, workspace.getUsedSpace().get().longValue());

    workspace.cleanup(0);
    assertEquals(0L, workspace.getUsedSpace().get().longValue());

    FileUtils.write(file, "asdf", StandardCharsets.UTF_8);
    assertEquals(4L, workspace.getUsedSpace().get().longValue());

    workspace.cleanup(100);
    assertEquals(4L, workspace.getUsedSpace().get().longValue());

    Thread.sleep(1100L);

    assertTrue(Paths.get(workspaceRoot().toString(), "test", "c1").toFile().exists());
    workspace.cleanup(1);
    assertEquals(0L, workspace.getUsedSpace().get().longValue());
    assertFalse(Paths.get(workspaceRoot().toString(), "test").toFile().exists());
  }

  // --- the HTTP fallback (new tests) ---

  @Test
  public void fallbackDownloadsAndCaches() throws Exception {
    final byte[] content = "remote content".getBytes(StandardCharsets.UTF_8);
    final ScriptedHttpClient http = new ScriptedHttpClient().respond(200, content, Map.of());
    final WorkspaceImpl workspace = workspace(new FakeWorkingFileRepository(), http, false);

    final File file = workspace.get(URI.create("http://other-node:8080/files/mediapackage/mp1/el1/video.mp4"));
    assertArrayEquals(content, Files.readAllBytes(file.toPath()));
    assertEquals(1, http.requests.size());
    assertEquals("GET", http.requests.get(0).method);
    assertFalse(http.requests.get(0).headers.containsKey("If-None-Match"));
    assertEquals(Paths.get(workspaceRoot().toString(), "http_other-node_8080", "files", "mediapackage", "mp1", "el1",
        "video.mp4").toFile().getAbsolutePath(), file.getAbsolutePath());
  }

  @Test
  public void fallbackSendsEtagAndKeepsFileOn304() throws Exception {
    final byte[] content = "cached".getBytes(StandardCharsets.UTF_8);
    final ScriptedHttpClient http = new ScriptedHttpClient()
        .respond(200, content, Map.of())
        .respond(304);
    final WorkspaceImpl workspace = workspace(new FakeWorkingFileRepository(), http, false);
    final URI uri = URI.create("http://example.org/a/b/file.txt");

    final File first = workspace.get(uri);
    final File second = workspace.get(uri);
    assertEquals(first, second);
    assertEquals(DigestUtils.md5Hex(content), http.requests.get(1).headers.get("If-None-Match"));
    assertArrayEquals(content, Files.readAllBytes(second.toPath()));
  }

  @Test
  public void fallbackNotFound() throws Exception {
    final ScriptedHttpClient http = new ScriptedHttpClient().respond(404);
    final WorkspaceImpl workspace = workspace(new FakeWorkingFileRepository(), http, false);
    assertThrows(NotFoundException.class, () -> workspace.get(URI.create("http://example.org/a/missing.txt")));
  }

  @Test
  public void fallbackConnectionErrorIsNotFound() throws Exception {
    // nothing scripted: the client throws an IOException
    final WorkspaceImpl workspace = workspace(new FakeWorkingFileRepository(), new ScriptedHttpClient(), false);
    assertThrows(NotFoundException.class, () -> workspace.get(URI.create("http://example.org/a/error.txt")));
  }

  @Test
  public void fallbackRetriesWithTokenOn202() throws Exception {
    final byte[] content = "ready now".getBytes(StandardCharsets.UTF_8);
    final ScriptedHttpClient http = new ScriptedHttpClient()
        .respond(202, new byte[0], Map.of("token", "abc"))
        .respond(200, content, Map.of());
    final WorkspaceImpl workspace = workspace(new FakeWorkingFileRepository(), http, false);

    final File file = workspace.get(URI.create("http://example.org/a/late.txt"));
    assertArrayEquals(content, Files.readAllBytes(file.toPath()));
    assertEquals(2, http.requests.size());
    assertEquals("token=abc", http.requests.get(1).uri.getQuery());
  }

  @Test
  public void readDownloadsAndDeletesTemporaryCopy() throws Exception {
    final byte[] content = "streamed".getBytes(StandardCharsets.UTF_8);
    final ScriptedHttpClient http = new ScriptedHttpClient().respond(200, content, Map.of());
    final WorkspaceImpl workspace = workspace(new FakeWorkingFileRepository(), http, false);

    try (InputStream in = workspace.read(URI.create("http://example.org/a/read.txt"))) {
      assertArrayEquals(content, in.readAllBytes());
    }
    try (var files = Files.walk(workspaceRoot())) {
      assertEquals(0, files.filter(Files::isRegularFile).count(), "the unique temporary copy is removed on close");
    }
  }

  @Test
  public void getFromMappedRepositoryNeedsNoHttp() throws Exception {
    final Path repoRoot = Files.createDirectories(tmp.resolve("repo"));
    final ScriptedHttpClient http = new ScriptedHttpClient();
    final WorkspaceImpl workspace = workspace(new FakeMappedWorkingFileRepository(repoRoot), http, false);
    final Path source = repoRoot.resolve("mediapackage/mp1/el1/video.txt");
    Files.createDirectories(source.getParent());
    Files.writeString(source, "on shared disk");

    final File file = workspace.get(URI.create(FakeWorkingFileRepository.BASE + "/mediapackage/mp1/el1/video.txt"));
    assertEquals("on shared disk", Files.readString(file.toPath()));
    assertTrue(http.requests.isEmpty());
  }

  @Test
  public void waitForResourcePollsHead() throws Exception {
    final ScriptedHttpClient http = new ScriptedHttpClient()
        .respond(404)
        .respond(200);
    final FakeWorkingFileRepository repo = new FakeWorkingFileRepository();
    final WorkspaceImpl workspace = workspace(repo, http, true);

    workspace.put("mp", "el", "f.txt", new java.io.ByteArrayInputStream(new byte[] {1}));
    assertEquals(2, http.requests.size());
    assertEquals("HEAD", http.requests.get(0).method);
    assertEquals(repo.getURI("mp", "el", "f.txt"), http.requests.get(0).uri);
  }
}
