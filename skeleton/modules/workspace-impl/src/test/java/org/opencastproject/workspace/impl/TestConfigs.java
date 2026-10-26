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

import org.opencastproject.assetmanager.util.SharedFilesystemConfig;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/** Plain-object configurations for tests that do not start Quarkus. */
final class TestConfigs {

  private TestConfigs() {
  }

  static WorkspaceConfig workspace(Path root, boolean waitForResource, Duration retryInterval) {
    return new WorkspaceConfig() {
      @Override public Optional<Path> rootDir() {
        return Optional.ofNullable(root);
      }
      @Override public boolean waitForResource() {
        return waitForResource;
      }
      @Override public Duration downloadRetryInterval() {
        return retryInterval;
      }
      @Override public Cleanup cleanup() {
        return new Cleanup() {
          @Override public Duration period() {
            return Duration.ZERO;
          }
          @Override public Duration maxAge() {
            return Duration.ofDays(30);
          }
        };
      }
    };
  }

  static SharedFilesystemConfig shared(Path storageDir) {
    return new SharedFilesystemConfig() {
      @Override public Optional<Path> storageDir() {
        return Optional.ofNullable(storageDir);
      }
      @Override public Optional<Path> assetManagerRoot() {
        return Optional.empty();
      }
      @Override public Optional<List<Path>> assetManagerExtraRoots() {
        return Optional.empty();
      }
      @Override public Optional<Path> downloadDirectory() {
        return Optional.empty();
      }
      @Override public Optional<String> downloadUrl() {
        return Optional.empty();
      }
    };
  }
}
