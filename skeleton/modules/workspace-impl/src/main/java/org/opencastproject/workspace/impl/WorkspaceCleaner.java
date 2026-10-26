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

import org.opencastproject.workspace.api.Workspace;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;

import io.quarkus.runtime.StartupEvent;
import io.quarkus.scheduler.Scheduled;
import io.quarkus.scheduler.Scheduler;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/**
 * Clears outdated {@link Workspace} files periodically. The job runs on the Quarkus scheduler (Quartz); period and
 * maximum age come from {@link WorkspaceConfig}.
 */
@ApplicationScoped
public class WorkspaceCleaner {

  private static final Logger logger = LoggerFactory.getLogger(WorkspaceCleaner.class);

  static final String JOB_ID = "workspace-cleaner";

  @Inject
  Scheduler scheduler;

  @Inject
  Workspace workspace;

  @Inject
  WorkspaceConfig config;

  void onStart(@Observes StartupEvent event) {
    schedule();
  }

  /** Schedule the job unless the period is not sensible. */
  void schedule() {
    final Duration period = config.cleanup().period();
    if (period.isZero() || period.isNegative()) {
      logger.debug("No workspace cleaner scheduled due to invalid scheduling period ({})", period);
      return;
    }
    logger.debug("Scheduling workspace cleaner to run every {}", period);
    scheduler.newJob(JOB_ID)
        .setInterval(period.toSeconds() + "s")
        .setConcurrentExecution(Scheduled.ConcurrentExecution.SKIP)
        .setTask(execution -> run())
        .schedule();
  }

  /** The job body. */
  void run() {
    logger.debug("Start workspace cleaner");
    final Duration maxAge = config.cleanup().maxAge();
    workspace.cleanup((int) Math.min(Integer.MAX_VALUE, maxAge.toSeconds() < 0 ? -1 : maxAge.toSeconds()));
    logger.debug("Finished workspace cleaner");
  }
}
