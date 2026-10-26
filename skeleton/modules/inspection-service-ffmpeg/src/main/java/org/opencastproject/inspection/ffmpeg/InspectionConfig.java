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

package org.opencastproject.inspection.ffmpeg;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import io.smallrye.config.WithName;

/**
 * Configuration of the media inspection service (ADR-0004), prefix {@code opencast.inspection}.
 *
 * <p>Old keys: {@code org.opencastproject.inspection.ffprobe.path} (a system property / config.properties entry, read
 * from the OSGi bundle context) is {@code opencast.inspection.ffprobe-path};
 * {@code job.load.inspect} / {@code job.load.enrich} of {@code etc/org.opencastproject.inspection.ffmpeg.MediaInspectionServiceImpl.cfg}
 * are {@code opencast.inspection.job-load.inspect} / {@code .enrich}.
 */
@ConfigMapping(prefix = "opencast.inspection")
public interface InspectionConfig {

  /** The ffprobe binary: a name looked up on the PATH or an absolute path. */
  @WithName("ffprobe-path")
  @WithDefault(FFmpegAnalyzer.FFPROBE_BINARY_DEFAULT)
  String ffprobePath();

  /** The load (in units of one core) of the jobs of this service. */
  @WithName("job-load")
  JobLoad jobLoad();

  interface JobLoad {

    /** Load introduced by an inspect job. */
    @WithDefault("0.2")
    float inspect();

    /** Load introduced by an enrich job. */
    @WithDefault("0.2")
    float enrich();
  }
}
