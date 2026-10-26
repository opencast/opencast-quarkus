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

package org.opencastproject.workingfilerepository.impl;

import org.opencastproject.workingfilerepository.api.WorkingFileRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Clear outdated files {@link WorkingFileRepository}. */
public class WorkingFileRepositoryCleaner {
  private static final Logger logger = LoggerFactory.getLogger(WorkingFileRepositoryCleaner.class);

  private final ScheduledExecutorService executor;
  private final WorkingFileRepository workingFileRepository;
  private final Duration maxAge;
  private final Duration period;
  private final List<String> collectionIds;

  protected WorkingFileRepositoryCleaner(WorkingFileRepository workingFileRepository, Duration period,
      Duration maxAge, List<String> collectionIds) {
    this.workingFileRepository = workingFileRepository;
    this.maxAge = maxAge;
    this.period = period;
    this.collectionIds = collectionIds;
    if (maxAge.isZero() || maxAge.isNegative() || period.isZero() || period.isNegative() || collectionIds.isEmpty()) {
      logger.debug("No cleanup scheduled due to invalid settings (period {}, max age {}, collections {})", period,
          maxAge, collectionIds);
      executor = null;
      return;
    }
    executor = Executors.newSingleThreadScheduledExecutor(r -> {
      Thread t = new Thread(r, "working-file-repository-cleaner");
      t.setDaemon(true);
      return t;
    });
  }

  /** Start the periodic cleanup (first run immediately, like the Quartz trigger did). */
  public void schedule() {
    if (executor == null) {
      logger.warn("Cancel scheduling of working file repository cleaner due to invalid settings");
      return;
    }
    logger.debug("Scheduling working file repository cleaner to run every {}.", period);
    executor.scheduleWithFixedDelay(this::runSafely, 0, period.toSeconds(), TimeUnit.SECONDS);
  }

  /** Shutdown the scheduler. */
  public void shutdown() {
    if (executor != null) {
      executor.shutdownNow();
    }
  }

  private void runSafely() {
    logger.debug("Start working file repository cleaner");
    try {
      cleanup();
    } catch (Exception e) {
      logger.error("An error occurred while cleaning working file repository", e);
    }
    logger.debug("Finished working file repository cleaner");
  }

  // call working file repository cleaner to clean up
  private void cleanup() {
    for (String collectionId : collectionIds) {
      try {
        workingFileRepository.cleanupOldFilesFromCollection(collectionId, maxAge.toDays());
      } catch (IOException e) {
        logger.error("Cleaning of collection with id:{} failed", collectionId, e);
      }
    }
    try {
      workingFileRepository.cleanupOldFilesFromMediaPackage(maxAge.toDays());
    } catch (IOException e) {
      logger.error("Cleaning of mediapackages failed", e);
    }
  }
}
