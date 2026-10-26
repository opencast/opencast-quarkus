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

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import io.smallrye.config.WithName;

import java.nio.file.Path;

/**
 * Configuration of the download distribution service (ADR-0004).
 * <p>
 * Old keys:
 * <ul>
 *   <li>{@code org.opencastproject.download.directory} (custom.properties, default
 *       {@code ${org.opencastproject.storage.dir}/downloads}) &rarr; {@code opencast.distribution-download.directory}</li>
 *   <li>{@code org.opencastproject.download.url} (custom.properties, default
 *       {@code ${org.opencastproject.server.url}/static}) &rarr; {@code opencast.distribution-download.url}</li>
 *   <li>{@code org.opencastproject.security.digest.user} (custom.properties; the user the availability check runs as)
 *       &rarr; {@code opencast.distribution-download.system-user}</li>
 *   <li>{@code job.load.download.distribute} / {@code job.load.download.retract} (etc/org.opencastproject.distribution.
 *       download.DownloadDistributionServiceImpl.cfg) &rarr; {@code opencast.distribution-download.job-load.distribute}
 *       / {@code .retract}</li>
 *   <li>{@code org.opencastproject.job.load.acceptexceeding} (config.properties) &rarr; the service registry key
 *       {@code opencast.service-registry.accept-job-loads-exceeding}, read here as the default of
 *       {@link #acceptJobLoadsExceeding()}</li>
 * </ul>
 * The directory and the URL default to the values of {@code opencast.shared-filesystem.download-directory} /
 * {@code .download-url} when those are set (the asset manager reads the same files through them), so an operator sets
 * the location once.
 */
@ConfigMapping(prefix = "opencast.distribution-download")
public interface DownloadDistributionConfig {

  /**
   * Directory published elements are written to: {@code <directory>/<orgId>/<channelId>/<mediaPackageId>/<elementId>/
   * <fileName>}. The layout below it is external contract (web servers such as nginx may serve it directly).
   */
  @WithDefault("${opencast.shared-filesystem.download-directory:${opencast.storage.dir:data/opencast}/downloads}")
  Path directory();

  /**
   * Base URL under which {@link #directory()} is served; the URL of a published element is
   * {@code <url>/<orgId>/<channelId>/<mediaPackageId>/<elementId>/<fileName>}.
   */
  @WithDefault("${opencast.shared-filesystem.download-url:${opencast.server.url:http://localhost:8080}/static}")
  String url();

  /** Name of the system user the availability check ({@code checkAvailability}) requests the published file as. */
  @WithName("system-user")
  @WithDefault("opencast_system_account")
  String systemUser();

  /** Load a distribute / retract job puts on the node. */
  @WithName("job-load")
  JobLoad jobLoad();

  /** Whether the service accepts a job whose load exceeds the maximum load of the node. */
  @WithName("accept-job-loads-exceeding")
  @WithDefault("${opencast.service-registry.accept-job-loads-exceeding:true}")
  boolean acceptJobLoadsExceeding();

  interface JobLoad {

    /** Load of a distribute job (old: job.load.download.distribute). */
    @WithDefault("0.1")
    float distribute();

    /** Load of a retract job (old: job.load.download.retract). */
    @WithDefault("0.1")
    float retract();
  }
}
