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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.workspace.api.Workspace;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.Map;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.enterprise.inject.Alternative;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * The scheduled cleanup, end to end: the job registered at startup removes files older than {@code max-age} from the
 * workspace root, and keeps younger ones.
 */
@QuarkusTest
@TestProfile(WorkspaceCleanerTest.Profile.class)
public class WorkspaceCleanerTest {

  static final Path ROOT = Path.of("target", "cleaner-test-workspace").toAbsolutePath();

  public static class Profile implements QuarkusTestProfile {
    @Override
    public Map<String, String> getConfigOverrides() {
      return Map.of(
          "opencast.workspace.root-dir", ROOT.toString(),
          "opencast.workspace.cleanup.period", "1s",
          "opencast.workspace.cleanup.max-age", "1h");
    }
  }

  @ApplicationScoped
  public static class TestRepository extends FakeWorkingFileRepository {
  }

  @Inject
  Workspace workspace;

  @Test
  public void jobRemovesOldFilesAndKeepsNewOnes() throws Exception {
    final Path old = Files.createDirectories(ROOT.resolve("old-dir")).resolve("old.bin");
    final Path young = Files.createDirectories(ROOT.resolve("young-dir")).resolve("young.bin");
    Files.writeString(old, "old");
    Files.writeString(young, "young");
    Files.setLastModifiedTime(old, FileTime.from(Instant.now().minusSeconds(3 * 3600)));

    final long deadline = System.currentTimeMillis() + 15_000;
    while (Files.exists(old) && System.currentTimeMillis() < deadline) {
      Thread.sleep(100);
    }
    assertFalse(Files.exists(old), "the scheduled cleanup removed the old file");
    assertTrue(Files.exists(young), "a young file survives");
    assertEquals(ROOT.toString(), workspace.rootDirectory());
  }
}
