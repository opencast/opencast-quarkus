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

package org.opencastproject.serviceregistry.impl;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Configuration of the service registry and the job dispatcher (ADR-0004). The old keys, all restart-only now:
 * <pre>
 * org.opencastproject.server.url / .nodename       (config.properties)   -> host-url / node-name
 * org.opencastproject.jobs.url                      (config.properties)   -> jobs-url
 * org.opencastproject.server.maxload                (config.properties)   -> max-load
 * org.opencastproject.job.load.acceptexceeding      (config.properties)   -> accept-job-loads-exceeding
 * org.opencastproject.encoding.workers(.threshold)  (config.properties)   -> encoding.workers / encoding.threshold
 * org.opencastproject.statistics.services.max_job_age                    -> statistics.max-job-age-days
 * ...serviceregistry.impl.ServiceRegistryJpaImpl.cfg: max.attempts, no.error.state.service.types, jobstats.collect
 *                                                   -> max-attempts-before-error-state, no-error-state-service-types,
 *                                                      statistics.collect-job-statistics
 * ...serviceregistry.impl.JobDispatcher.cfg: dispatch.interval, dispatch.lock.timeout
 *                                                   -> dispatch.interval, dispatch.lock-timeout
 * </pre>
 */
@ConfigMapping(prefix = "opencast.service-registry")
public interface ServiceRegistryConfig {

  /**
   * Base URL of this node, with protocol and port but without any service path; the key of its host registration.
   * Defaults to {@code opencast.node.url}, the node identity setting.
   */
  @WithDefault("${opencast.node.url:http://localhost:8080}")
  String hostUrl();

  /** Base URL used for the job URIs; defaults to {@link #hostUrl()}. */
  Optional<String> jobsUrl();

  /** Descriptive name of this node (admin, worker01, ...). Defaults to {@code opencast.node.name} if set. */
  @WithDefault("${opencast.node.name:}")
  Optional<String> nodeName();

  /** The maximum load this node accepts; defaults to the number of cores. */
  Optional<Float> maxLoad();

  /** Whether a service accepts a job whose load exceeds the maximum load of its node. */
  @WithDefault("true")
  boolean acceptJobLoadsExceeding();

  /**
   * Number of failed jobs on a service before it is set to the error state; -1 disables error states. A service in
   * the error state is not chosen by the dispatcher.
   */
  @WithDefault("-1")
  int maxAttemptsBeforeErrorState();

  /** Service types that never go to the error state. */
  Optional<List<String>> noErrorStateServiceTypes();

  /** Interval of the check whether the job producing services of the other nodes still respond. */
  @WithDefault("60s")
  Duration heartbeatInterval();

  Dispatch dispatch();

  Encoding encoding();

  Statistics statistics();

  interface Dispatch {
    /**
     * Delay between two dispatch rounds; {@code 0} excludes this node from the candidates that can be elected
     * dispatcher. Values between 0 and 1 s are raised to 1 s. Dispatching is on by default on every node: the
     * elected leader is decided at runtime (lease in the database).
     */
    @WithDefault("2s")
    Duration interval();

    /** How long the dispatcher lease is valid without renewal; defaults to three dispatch intervals. */
    Optional<Duration> lockTimeout();
  }

  interface Encoding {
    /** Base URLs of nodes that are preferred for composer (encoding) jobs while their load is below the threshold. */
    Optional<List<String>> workers();

    /** Load factor (current load / maximum load, 0 to 1) up to which the preferred encoding workers are chosen. */
    @WithDefault("0.0")
    double threshold();
  }

  interface Statistics {
    /** Whether the service statistics include job counts and run times (an expensive query). */
    @WithDefault("false")
    boolean collectJobStatistics();

    /** Jobs older than this many days are not considered for the service statistics. */
    @WithDefault("14")
    int maxJobAgeDays();
  }
}
