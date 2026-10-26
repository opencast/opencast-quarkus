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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.job.api.Job;
import org.opencastproject.job.api.Job.Status;
import org.opencastproject.persistence.DBSessionFactory;
import org.opencastproject.security.api.SecurityConstants;
import org.opencastproject.serviceregistry.api.ServiceRegistration;

import io.quarkus.test.junit.QuarkusTest;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

/**
 * The dispatch design of ADR-0006 on a database shared by several registry instances, each acting as a node: the least
 * loaded node gets the job, one node at a time dispatches (lease), nodes in maintenance mode get nothing, and a service
 * that does not answer the heartbeat is taken offline.
 */
@QuarkusTest
public class DispatchTest {

  private static final String TYPE = "org.opencastproject.dispatchtest";
  private static final String PATH = "/dispatchtest";
  private static final String NODE_A = "http://127.0.0.2:8080";
  private static final String NODE_B = "http://127.0.0.3:8080";
  private static final String NODE_C = "http://127.0.0.4:8080";

  @Inject
  DBSessionFactory sessions;

  private TestDispatchHttpClient http;
  private ServiceRegistryJpaImpl registryA;
  private JobDispatcher dispatcherA;

  @BeforeEach
  void setUp() throws Exception {
    RegistryFixture.clean(sessions);
    http = new TestDispatchHttpClient();
    registryA = registry(NODE_A, http, 1f);
    dispatcherA = dispatcher(registryA);
    // the nodes: A has a maximum load of 1, B of 2, C of 4
    registryA.registerHost(NODE_B, "127.0.0.3", "b", 1024, 1, 2f);
    registryA.registerHost(NODE_C, "127.0.0.4", "c", 1024, 1, 4f);
    for (String node : List.of(NODE_A, NODE_B, NODE_C)) {
      registryA.registerService(TYPE, node, PATH, true);
    }
  }

  @AfterEach
  void tearDown() {
    dispatcherA.deactivate();
  }

  private ServiceRegistryJpaImpl registry(String host, DispatchHttpClient client, float maxLoad) {
    var config = new TestConfig(host);
    config.maxLoad = maxLoad;
    return RegistryFixture.registry(sessions, config, client);
  }

  private JobDispatcher dispatcher(ServiceRegistryJpaImpl registry) throws Exception {
    var dispatcher = RegistryFixture.dispatcher(sessions, registry);
    dispatcher.enableDispatching(60);
    return dispatcher;
  }

  private Job job(float load) throws Exception {
    return registryA.createJob(NODE_A, TYPE, "op", List.of("arg"), null, true, null, load);
  }

  private static String dispatchUrl(String node) {
    return node + "/internal" + PATH + "/dispatch";
  }

  @Test
  void jobGoesToTheLeastLoadedNodeThroughTheInternalPath() throws Exception {
    // all nodes are idle: the tie is decided by the node with the highest maximum load
    Job first = job(1f);
    dispatcherA.getJobDispatcherRunnable().run();

    assertEquals(1, http.requests.size());
    var request = http.requests.get(0);
    assertEquals("POST", request.method());
    assertEquals(dispatchUrl(NODE_C), request.url());
    assertEquals(Long.toString(first.getId()), request.form().get("id"));
    assertEquals("op", request.form().get("operation"));
    assertNotNull(request.headers().get(SecurityConstants.ORGANIZATION_HEADER));
    assertEquals("anonymous", request.headers().get(SecurityConstants.USER_HEADER));
    // the node that accepted the job (204) is where the job is dispatching; the remote service sets it to running
    Job dispatched = registryA.getJob(first.getId());
    assertEquals(Status.DISPATCHING, dispatched.getStatus());
    assertEquals(NODE_C, dispatched.getProcessingHost());
  }

  @Test
  void loadDecidesWhereTheNextJobsGo() throws Exception {
    // the running job of the remote node counts for its load: C 1/4, B 0/2, A 0/1 -> B, then C (1/4 < 1/2) ...
    var running = job(1f);
    running.setStatus(Status.RUNNING);
    running.setJobType(TYPE);
    running.setProcessingHost(NODE_C);
    registryA.updateJob(running);

    job(1f);
    dispatcherA.getJobDispatcherRunnable().run();
    assertEquals(dispatchUrl(NODE_B), http.requests.get(0).url());
  }

  @Test
  void nodesInMaintenanceModeGetNoJobs() throws Exception {
    registryA.setMaintenanceStatus(NODE_C, true);
    job(1f);
    dispatcherA.getJobDispatcherRunnable().run();
    assertEquals(dispatchUrl(NODE_B), http.requests.get(0).url());

    // with all nodes in maintenance mode nothing is sent and the job stays queued
    http.reset();
    registryA.setMaintenanceStatus(NODE_A, true);
    registryA.setMaintenanceStatus(NODE_B, true);
    Job waiting = job(1f);
    dispatcherA.getJobDispatcherRunnable().run();
    assertTrue(http.requests.isEmpty(), "nothing is dispatched to nodes in maintenance mode");
    assertEquals(Status.QUEUED, registryA.getJob(waiting.getId()).getStatus());

    // leaving maintenance mode makes the node a candidate again
    registryA.setMaintenanceStatus(NODE_A, false);
    dispatcherA.getJobDispatcherRunnable().run();
    assertEquals(dispatchUrl(NODE_A), http.requests.get(0).url());
  }

  @Test
  void refusingNodesAreSkippedAndAnUnreachableNodeDoesNotStopTheDispatch() throws Exception {
    http.handler = request -> {
      if (request.url().startsWith(NODE_C)) {
        return new DispatchHttpClient.Response(503, "busy");
      }
      if (request.url().startsWith(NODE_B)) {
        throw new IOException("connection refused");
      }
      return new DispatchHttpClient.Response(204, "");
    };
    Job job = job(1f);
    dispatcherA.getJobDispatcherRunnable().run();

    // C refuses, B can not be reached, A takes the job
    assertEquals(List.of(dispatchUrl(NODE_C), dispatchUrl(NODE_B), dispatchUrl(NODE_A)),
        http.requests.stream().map(TestDispatchHttpClient.Request::url).toList());
    assertEquals(NODE_A, registryA.getJob(job.getId()).getProcessingHost());
  }

  @Test
  void onlyOneOfTwoRegistriesDispatches() throws Exception {
    var httpB = new TestDispatchHttpClient();
    var registryB = registry(NODE_B, httpB, 2f);
    var dispatcherB = dispatcher(registryB);
    try {
      job(1f);
      // A is first: it wins the lease and dispatches, B finds the lease taken and skips the round
      dispatcherA.getJobDispatcherRunnable().run();
      dispatcherB.getJobDispatcherRunnable().run();
      assertEquals(1, http.requests.size());
      assertTrue(httpB.requests.isEmpty());

      // while A holds the lease B can not dispatch, even for new jobs
      job(1f);
      dispatcherB.getJobDispatcherRunnable().run();
      assertTrue(httpB.requests.isEmpty());

      // A hands off the lease (shutdown, or the lease expires): B takes over and dispatches the waiting job
      dispatcherA.deactivate();
      dispatcherB.getJobDispatcherRunnable().run();
      assertEquals(1, httpB.requests.size());
    } finally {
      dispatcherB.deactivate();
    }
  }

  @Test
  void anotherRegistryTakesOverWhenTheLeaseExpires() throws Exception {
    var httpB = new TestDispatchHttpClient();
    var registryB = registry(NODE_B, httpB, 2f);
    var dispatcherB = RegistryFixture.dispatcher(sessions, registryB);
    dispatcherB.enableDispatching(1);
    dispatcherA.enableDispatching(1);
    try {
      job(1f);
      dispatcherA.getJobDispatcherRunnable().run();
      assertEquals(1, http.requests.size());

      job(1f);
      dispatcherB.getJobDispatcherRunnable().run();
      assertTrue(httpB.requests.isEmpty(), "A holds the lease");

      Thread.sleep(Duration.ofMillis(1500));
      dispatcherB.getJobDispatcherRunnable().run();
      assertEquals(1, httpB.requests.size(), "the lease of A expired, B dispatches");
    } finally {
      dispatcherB.deactivate();
    }
  }

  @Test
  void aServiceThatDoesNotAnswerTheHeartbeatIsTakenOffline() throws Exception {
    var heartbeat = registryA.new JobProducerHeartbeat();
    // everything answers: nothing changes
    http.handler = request -> new DispatchHttpClient.Response(200, "");
    heartbeat.run();
    assertEquals(3, http.requestsTo("/internal" + PATH + "/dispatch").size());
    assertTrue(registryA.getServiceRegistration(TYPE, NODE_C).isOnline());

    // C stops answering: the first miss puts it on the watch list, the second one takes it offline
    http.handler = request -> {
      if (request.url().startsWith(NODE_C)) {
        throw new IOException("timeout");
      }
      return new DispatchHttpClient.Response(200, "");
    };
    assertEquals("HEAD", http.requests.get(0).method());
    heartbeat.run();
    assertTrue(registryA.getServiceRegistration(TYPE, NODE_C).isOnline(), "first miss: only watched");
    heartbeat.run();
    ServiceRegistration c = registryA.getServiceRegistration(TYPE, NODE_C);
    assertFalse(c.isOnline(), "second miss: offline");
    assertTrue(registryA.getServiceRegistration(TYPE, NODE_B).isOnline());

    // an offline service gets no jobs
    job(1f);
    http.reset();
    dispatcherA.getJobDispatcherRunnable().run();
    assertTrue(http.requestsTo(NODE_C).isEmpty());

    // and it is put back online as soon as it answers again
    http.handler = request -> new DispatchHttpClient.Response(200, "");
    heartbeat.run();
    assertTrue(registryA.getServiceRegistration(TYPE, NODE_C).isOnline());
  }

  @Test
  void unexpectedAnswersCountAsMissedHeartbeats() throws Exception {
    var heartbeat = registryA.new JobProducerHeartbeat();
    http.handler = request -> request.url().startsWith(NODE_B) ? new DispatchHttpClient.Response(500, "")
        : new DispatchHttpClient.Response(200, "");
    heartbeat.run();
    heartbeat.run();
    assertFalse(registryA.getServiceRegistration(TYPE, NODE_B).isOnline());
    assertTrue(registryA.getServiceRegistration(TYPE, NODE_A).isOnline());
  }
}
