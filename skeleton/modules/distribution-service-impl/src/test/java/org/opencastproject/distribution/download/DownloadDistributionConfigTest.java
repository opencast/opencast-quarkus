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

package org.opencastproject.distribution.download;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Map;

/** The defaults the module ships (they reproduce etc/custom.properties) and the keys that override them. */
public class DownloadDistributionConfigTest {

  private static DownloadDistributionConfig config(Map<String, String> values) {
    SmallRyeConfig config = new SmallRyeConfigBuilder().addDefaultInterceptors()
        .withMapping(DownloadDistributionConfig.class).withSources(new io.smallrye.config.PropertiesConfigSource(
            values, "test", 500)).build();
    return config.getConfigMapping(DownloadDistributionConfig.class);
  }

  @Test
  void shippedDefaultsAreTheOnesOfCustomProperties() {
    // org.opencastproject.download.directory=${org.opencastproject.storage.dir}/downloads
    // org.opencastproject.download.url=${org.opencastproject.server.url}/static
    DownloadDistributionConfig config = config(Map.of("opencast.storage.dir", "/srv/opencast",
        "opencast.server.url", "https://oc.example.org"));
    assertEquals(Path.of("/srv/opencast/downloads"), config.directory());
    assertEquals("https://oc.example.org/static", config.url());
    assertEquals("opencast_system_account", config.systemUser());
    assertEquals(0.1f, config.jobLoad().distribute());
    assertEquals(0.1f, config.jobLoad().retract());
    assertTrue(config.acceptJobLoadsExceeding());
  }

  @Test
  void withoutAnyConfigurationItWorksOnTheDevelopmentDefaults() {
    DownloadDistributionConfig config = config(Map.of());
    assertEquals(Path.of("data/opencast/downloads"), config.directory());
    assertEquals("http://localhost:8080/static", config.url());
  }

  @Test
  void theSharedFilesystemKeysOfTheAssetManagerAreFollowed() {
    DownloadDistributionConfig config = config(Map.of(
        "opencast.shared-filesystem.download-directory", "/mnt/shared/downloads",
        "opencast.shared-filesystem.download-url", "https://cdn.example.org/media"));
    assertEquals(Path.of("/mnt/shared/downloads"), config.directory());
    assertEquals("https://cdn.example.org/media", config.url());
  }

  @Test
  void theOwnKeysWinAndTheServiceRegistryKeyIsTheDefaultOfAcceptExceeding() {
    DownloadDistributionConfig config = config(Map.of(
        "opencast.shared-filesystem.download-directory", "/mnt/shared/downloads",
        "opencast.distribution-download.directory", "/data/dl",
        "opencast.distribution-download.url", "https://dl.example.org",
        "opencast.distribution-download.job-load.distribute", "0.5",
        "opencast.distribution-download.job-load.retract", "0.2",
        "opencast.service-registry.accept-job-loads-exceeding", "false"));
    assertEquals(Path.of("/data/dl"), config.directory());
    assertEquals("https://dl.example.org", config.url());
    assertEquals(0.5f, config.jobLoad().distribute());
    assertEquals(0.2f, config.jobLoad().retract());
    assertFalse(config.acceptJobLoadsExceeding());
  }
}
