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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.job.api.Job;
import org.opencastproject.persistence.DBSessionFactory;
import org.opencastproject.serviceregistry.api.ServiceRegistry;

import io.quarkus.test.junit.QuarkusTest;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

/**
 * The whole node-to-node protocol of ADR-0006 over real HTTP on the test application: a registry (acting as the
 * dispatching node) posts the job to the {@code /internal/nop/dispatch} endpoint of the node, the endpoint hands it to
 * the job producer, which runs it and updates the job through the registry; the heartbeat uses HEAD on the same path.
 * The default {@link JdkDispatchHttpClient} is used (without TLS here: the test application is plain HTTP).
 */
@QuarkusTest
public class NopDispatchEndToEndTest {

  private static final String NOP = "org.opencastproject.nop";

  @Inject
  DBSessionFactory sessions;

  @Inject
  ServiceRegistry appRegistry;

  @Inject
  DispatchHttpClient httpClient;

  private ServiceRegistryJpaImpl dispatching;
  private String node;

  @BeforeEach
  void setUp() throws Exception {
    RegistryFixture.clean(sessions);
    node = appRegistry.getRegistryHostname();
    // the application node offers the nop service
    appRegistry.registerHost(node, "127.0.0.1", "app", 1024, 4, 4f);
    appRegistry.registerService(NOP, node, "/nop", true);
    // another registry instance on the same database is the dispatching node, with its own client to the application
    var config = new TestConfig("http://127.0.0.5:8080");
    dispatching = RegistryFixture.registry(sessions, config, httpClient);
  }

  private Job waitFor(long id, Job.Status status) throws Exception {
    long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
    Job job = dispatching.getJob(id);
    while (job.getStatus() != status && System.nanoTime() < deadline) {
      Thread.sleep(50);
      job = dispatching.getJob(id);
    }
    return job;
  }

  @Test
  void aNopJobIsDispatchedToTheNodeAndRun() throws Exception {
    Job job = dispatching.createJob(node, NOP, "nop", List.of(), null, true, null, 0.5f);
    assertEquals(Job.Status.QUEUED, job.getStatus());

    var dispatcher = RegistryFixture.dispatcher(sessions, dispatching);
    dispatcher.enableDispatching(60);
    try {
      dispatcher.getJobDispatcherRunnable().run();

      Job finished = waitFor(job.getId(), Job.Status.FINISHED);
      assertEquals(Job.Status.FINISHED, finished.getStatus());
      assertEquals(NopServiceImpl.PAYLOAD, finished.getPayload());
      assertEquals(node, finished.getProcessingHost());
    } finally {
      dispatcher.deactivate();
    }
  }

  @Test
  void aJobTheServiceCanNotTakeStaysQueuedAndTheHeartbeatSeesTheService() throws Exception {
    // the heartbeat of the dispatching node: HEAD /internal/nop/dispatch answers 200
    var heartbeat = dispatching.new JobProducerHeartbeat();
    heartbeat.run();
    heartbeat.run();
    assertTrue(dispatching.getServiceRegistration(NOP, node).isOnline());

    // a service type that exists in the registry but has no endpoint on the node (404): not dispatched, no crash
    appRegistry.registerService("org.opencastproject.nowhere", node, "/nowhere", true);
    Job job = dispatching.createJob(node, "org.opencastproject.nowhere", "x", List.of(), null, true, null, 0.5f);
    var dispatcher = RegistryFixture.dispatcher(sessions, dispatching);
    dispatcher.enableDispatching(60);
    try {
      dispatcher.getJobDispatcherRunnable().run();
      assertEquals(Job.Status.QUEUED, dispatching.getJob(job.getId()).getStatus());
      assertNull(dispatching.getJob(job.getId()).getProcessingHost());
    } finally {
      dispatcher.deactivate();
    }
  }
}
