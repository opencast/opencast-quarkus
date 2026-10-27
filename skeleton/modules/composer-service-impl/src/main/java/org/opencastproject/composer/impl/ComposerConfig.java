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

package org.opencastproject.composer.impl;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Configuration of the composer service (ADR-0004), restart-only. The old keys:
 * <pre>
 * org.opencastproject.composer.ffmpeg.path          (config.properties)    -> ffmpeg-path
 * org.opencastproject.job.load.acceptexceeding      (config.properties)    -> accept-job-loads-exceeding
 *                                                         (default: opencast.service-registry.accept-job-loads-exceeding)
 * ...composer.impl.ComposerServiceImpl.cfg:
 *   job.load.max.multiple.profiles                                         -> job-load.max-multiple-profiles
 *   job.load.factor.process.smil                                           -> job-load.factor-process-smil
 *   job.load.factor.multiencode                                            -> job-load.factor-multi-encode
 *   org.composer.process_smil.edit.transition.duration                     -> process-smil.transition-duration
 *   org.composer.multi_encode.trim.milliseconds                            -> multi-encode.trim-milliseconds
 *   org.composer.multi_encode.fade.milliseconds                            -> multi-encode.fade-milliseconds
 * etc/encoding/*.properties                                                -> content type {@code encoding}
 *                                                                             ({@code opencast.content.sources.encoding.path})
 * </pre>
 */
@ConfigMapping(prefix = "opencast.composer")
public interface ComposerConfig {

  /** The ffmpeg binary: a command found on the {@code PATH} or the absolute path of the executable. */
  @WithDefault("ffmpeg")
  String ffmpegPath();

  /** Whether the service accepts a job whose load exceeds the maximum load of this node. */
  @WithDefault("${opencast.service-registry.accept-job-loads-exceeding:true}")
  boolean acceptJobLoadsExceeding();

  JobLoad jobLoad();

  ProcessSmil processSmil();

  MultiEncode multiEncode();

  interface JobLoad {
    /** The maximum job load of operations that use several profiles (process smil, multi encode). */
    @WithDefault("0.8")
    float maxMultipleProfiles();

    /** Factor applied to the sum of the profile loads of a process-smil job. */
    @WithDefault("0.5")
    float factorProcessSmil();

    /** Factor applied to the sum of the profile loads of a multi-encode job. */
    @WithDefault("0.5")
    float factorMultiEncode();
  }

  interface ProcessSmil {
    /** Duration of the transition between two clips in seconds. */
    @WithDefault("2.0")
    float transitionDuration();
  }

  interface MultiEncode {
    /** Removed from the beginning of every multi-encoded video, in milliseconds (lip sync workaround). */
    @WithDefault("0")
    int trimMilliseconds();

    /** Duration of the fade in and the fade out of a multi-encoded video, in milliseconds. */
    @WithDefault("0")
    int fadeMilliseconds();
  }
}
