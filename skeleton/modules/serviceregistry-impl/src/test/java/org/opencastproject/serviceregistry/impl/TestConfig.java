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

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/** A mutable {@link ServiceRegistryConfig} for tests that build a registry by hand. */
public class TestConfig implements ServiceRegistryConfig {

  public String hostUrl = "http://localhost:8080";
  public String nodeName = "test";
  public Float maxLoad = null;
  public boolean acceptJobLoadsExceeding = true;
  public int maxAttemptsBeforeErrorState = -1;
  public List<String> noErrorStateServiceTypes = null;
  public Duration heartbeatInterval = Duration.ofSeconds(60);
  public Duration dispatchInterval = Duration.ofSeconds(600);
  public Duration dispatchLockTimeout = null;
  public List<String> encodingWorkers = null;
  public double encodingThreshold = 0.0;
  public boolean collectJobStatistics = false;
  public int maxJobAgeDays = 14;

  public TestConfig() {
  }

  public TestConfig(String hostUrl) {
    this.hostUrl = hostUrl;
  }

  @Override
  public String hostUrl() {
    return hostUrl;
  }

  @Override
  public Optional<String> jobsUrl() {
    return Optional.empty();
  }

  @Override
  public Optional<String> nodeName() {
    return Optional.ofNullable(nodeName);
  }

  @Override
  public Optional<Float> maxLoad() {
    return Optional.ofNullable(maxLoad);
  }

  @Override
  public boolean acceptJobLoadsExceeding() {
    return acceptJobLoadsExceeding;
  }

  @Override
  public int maxAttemptsBeforeErrorState() {
    return maxAttemptsBeforeErrorState;
  }

  @Override
  public Optional<List<String>> noErrorStateServiceTypes() {
    return Optional.ofNullable(noErrorStateServiceTypes);
  }

  @Override
  public Duration heartbeatInterval() {
    return heartbeatInterval;
  }

  @Override
  public Dispatch dispatch() {
    return new Dispatch() {
      @Override
      public Duration interval() {
        return dispatchInterval;
      }

      @Override
      public Optional<Duration> lockTimeout() {
        return Optional.ofNullable(dispatchLockTimeout);
      }
    };
  }

  @Override
  public Encoding encoding() {
    return new Encoding() {
      @Override
      public Optional<List<String>> workers() {
        return Optional.ofNullable(encodingWorkers);
      }

      @Override
      public double threshold() {
        return encodingThreshold;
      }
    };
  }

  @Override
  public Statistics statistics() {
    return new Statistics() {
      @Override
      public boolean collectJobStatistics() {
        return collectJobStatistics;
      }

      @Override
      public int maxJobAgeDays() {
        return maxJobAgeDays;
      }
    };
  }
}
