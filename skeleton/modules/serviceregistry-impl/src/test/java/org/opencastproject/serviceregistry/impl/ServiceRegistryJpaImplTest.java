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

import static org.opencastproject.serviceregistry.impl.JUnit4Asserts.assertEquals;
import static org.opencastproject.serviceregistry.impl.JUnit4Asserts.assertThrows;

import org.opencastproject.job.api.Job;
import org.opencastproject.job.api.Job.Status;
import org.opencastproject.job.api.JobBarrier;
import org.opencastproject.persistence.DBSessionFactory;
import org.opencastproject.serviceregistry.api.ServiceRegistration;
import org.opencastproject.serviceregistry.api.ServiceRegistryException;
import org.opencastproject.serviceregistry.api.ServiceState;
import org.opencastproject.serviceregistry.api.SystemLoad;
import org.opencastproject.serviceregistry.impl.ServiceRegistryJpaImpl.JobProducerHeartbeat;
import org.opencastproject.util.NotFoundException;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.quarkus.test.junit.QuarkusTest;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Dispatching, error states and job times of the registry; the tests of the old module of the same name. */
@QuarkusTest
public class ServiceRegistryJpaImplTest {
  private static final Logger logger = LoggerFactory.getLogger(ServiceRegistryJpaImplTest.class);
  private Job undispatchableJob1 = null;
  private Job undispatchableJob2 = null;
  private ServiceRegistryJpaImpl serviceRegistryJpaImpl = null;
  private JobDispatcher jobDispatcher = null;
  private TestConfig config;
  private TestDispatchHttpClient httpClient;

  @Inject
  DBSessionFactory sessions;

  private static final String TEST_SERVICE = "ingest";
  private static final String TEST_SERVICE_2 = "compose";
  private static final String TEST_SERVICE_3 = "org.opencastproject.workflow";
  private static final String TEST_SERVICE_FAIRNESS = "fairness";
  private static final String TEST_OPERATION = "ingest";
  private static final String TEST_PATH = "/ingest";
  private static final String TEST_PATH_2 = "/compose";
  private static final String TEST_PATH_3 = "/workflow";
  private static final String TEST_HOST = "http://localhost:8080";
  private static final String TEST_HOST_OTHER = "http://otherhost:8080";
  private static final String TEST_HOST_THIRD = "http://thirdhost:8080";

  private static final long JOB_BARRIER_TIMEOUT = 100L; //in ms
  private static final long DISPATCH_START_DELAY = 10L; //in ms

  @BeforeEach
  public void setUp() throws Exception {
    RegistryFixture.clean(sessions);
    config = new TestConfig();
    httpClient = new TestDispatchHttpClient();
    // The mock answers 503 for the ingest and workflow paths and 204 for all others, like the mock of the old test
    httpClient.handler = TestDispatchHttpClient.statusFor(Map.of(TEST_PATH + "/dispatch", 503,
        TEST_PATH_3 + "/dispatch", 503), 204)::apply;
    serviceRegistryJpaImpl = RegistryFixture.registry(sessions, config, httpClient);
    jobDispatcher = RegistryFixture.dispatcher(sessions, serviceRegistryJpaImpl);
    // the lease can be won by the manually triggered runs, a periodic dispatch is not scheduled
    jobDispatcher.enableDispatching(600);
    registerTestHostAndService();
  }

  @AfterEach
  public void tearDown() {
    jobDispatcher.scheduledExecutor.shutdownNow();
    if (serviceRegistryJpaImpl.scheduledExecutor != null) {
      serviceRegistryJpaImpl.scheduledExecutor.shutdownNow();
    }
    jobDispatcher.deactivate();
  }

  public void setUpUndispatchableJobs() throws ServiceRegistryException, NotFoundException {
    undispatchableJob1 = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE, TEST_OPERATION, null, null, false,
            null);
    undispatchableJob2 = serviceRegistryJpaImpl.createJob(TEST_HOST_OTHER, TEST_SERVICE, TEST_OPERATION, null, null,
            false, null);
    undispatchableJob1.setDateStarted(new Date());
    undispatchableJob1.setStatus(Status.RUNNING);
    undispatchableJob2.setDateStarted(new Date());
    undispatchableJob2.setStatus(Status.RUNNING);
    undispatchableJob1 = serviceRegistryJpaImpl.updateJob(undispatchableJob1);
    undispatchableJob2 = serviceRegistryJpaImpl.updateJob(undispatchableJob2);

  }

  private void registerTestHostAndService() throws ServiceRegistryException {
    // register the hosts, service must be activated at this point
    serviceRegistryJpaImpl.registerHost(TEST_HOST, "127.0.0.1", "test", 1024, 1, 1);
    serviceRegistryJpaImpl.registerHost(TEST_HOST_OTHER, "127.0.0.1", "test_other", 1024, 1, 2);
    serviceRegistryJpaImpl.registerHost(TEST_HOST_THIRD, "127.0.0.1", "test_third", 1024, 1, 4);
    serviceRegistryJpaImpl.registerService(TEST_SERVICE, TEST_HOST, TEST_PATH);
    serviceRegistryJpaImpl.registerService(TEST_SERVICE, TEST_HOST_OTHER, TEST_PATH);
    serviceRegistryJpaImpl.registerService(TEST_SERVICE_2, TEST_HOST, TEST_PATH_2);
    serviceRegistryJpaImpl.registerService(TEST_SERVICE_FAIRNESS, TEST_HOST, TEST_PATH_2);
    serviceRegistryJpaImpl.registerService(TEST_SERVICE_FAIRNESS, TEST_HOST_OTHER, TEST_PATH_2);
    serviceRegistryJpaImpl.registerService(TEST_SERVICE_FAIRNESS, TEST_HOST_THIRD, TEST_PATH_2);
  }

  // Avoid a race condition with the dispatch loop by only running dispatch in a controlled way during the test
  private java.util.concurrent.ScheduledFuture<?> launchDispatcherOnce(boolean withProducerHeartBeat) {
    // Stop current scheduled executors so dispatch can be launched in a controlled way in each test
    if (serviceRegistryJpaImpl.scheduledExecutor != null) {
      serviceRegistryJpaImpl.scheduledExecutor.shutdown();
    }
    serviceRegistryJpaImpl.scheduledExecutor = (ScheduledThreadPoolExecutor) Executors.newScheduledThreadPool(1);
    var dispatch = jobDispatcher.scheduledExecutor.schedule(jobDispatcher.getJobDispatcherRunnable(),
        DISPATCH_START_DELAY, TimeUnit.MILLISECONDS);

    if (withProducerHeartBeat) {
      JobProducerHeartbeat jph = serviceRegistryJpaImpl.new JobProducerHeartbeat();
      serviceRegistryJpaImpl.scheduledExecutor.schedule(jph, DISPATCH_START_DELAY, TimeUnit.MILLISECONDS);
    }
    return dispatch;
  }

  @Test
  public void testDeleteJobInvalidJobId() throws Exception {
    assertThrows(NotFoundException.class, () -> serviceRegistryJpaImpl.removeJobs(Collections.singletonList(1L)));
  }

  @Test
  public void testCancelUndispatchablesOrphanedByActivatingNode() throws Exception {
    setUpUndispatchableJobs();
    // verify the current running status
    undispatchableJob1 = serviceRegistryJpaImpl.getJob(undispatchableJob1.getId());
    assertEquals(Status.RUNNING, undispatchableJob1.getStatus());
    undispatchableJob2 = serviceRegistryJpaImpl.getJob(undispatchableJob2.getId());
    assertEquals(Status.RUNNING, undispatchableJob2.getStatus());

    // reactivate and expect local undispatchable job to be canceled, but not the remote job
    serviceRegistryJpaImpl.activate();
    logger.info("Undispatachable job 1 " + undispatchableJob1.getId());
    undispatchableJob1 = serviceRegistryJpaImpl.getJob(undispatchableJob1.getId());
    assertEquals(Status.CANCELLED, undispatchableJob1.getStatus());
    logger.info("Undispatachable job 1 " + undispatchableJob2.getId());
    undispatchableJob2 = serviceRegistryJpaImpl.getJob(undispatchableJob2.getId());
    assertEquals(Status.RUNNING, undispatchableJob2.getStatus());
  }

  @Test
  public void testHostAddedToPriorityList() throws Exception {
    Job testJob = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE, TEST_OPERATION, null, null, true, null);
    JobBarrier barrier = new JobBarrier(null, serviceRegistryJpaImpl, testJob);
    launchDispatcherOnce(false);
    try {
      barrier.waitForJobs(JOB_BARRIER_TIMEOUT);
      JUnit4Asserts.fail("Did not receive a timeout exception");
    } catch (Exception e) {
      JUnit4Asserts.assertEquals(1, jobDispatcher.dispatchPriorityList.size());
    }
  }

  @Test
  public void testHostAddedToPriorityListExceptWorkflowType() throws Exception {
    serviceRegistryJpaImpl.registerService(TEST_SERVICE_3, TEST_HOST, TEST_PATH_3);
    Job testJob = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE_3, TEST_OPERATION, null, null, true, null);
    JobBarrier barrier = new JobBarrier(null, serviceRegistryJpaImpl, testJob);
    launchDispatcherOnce(false);
    try {
      barrier.waitForJobs(JOB_BARRIER_TIMEOUT);
      JUnit4Asserts.fail("Did not receive a timeout exception");
    } catch (Exception e) {
      JUnit4Asserts.assertEquals(0, jobDispatcher.dispatchPriorityList.size());
    } finally {
      // extra clean up
      serviceRegistryJpaImpl.unRegisterService(TEST_SERVICE_3, TEST_HOST);
    }
  }

  @Test
  public void testHostsBeingRemovedFromPriorityList() throws Exception {
    jobDispatcher.dispatchPriorityList.put(0L, TEST_HOST);
    Job testJob = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE_2, TEST_OPERATION, null, null, true, null);
    JobBarrier barrier = new JobBarrier(null, serviceRegistryJpaImpl, testJob);
    launchDispatcherOnce(false);
    try {
      barrier.waitForJobs(JOB_BARRIER_TIMEOUT);
      JUnit4Asserts.fail("Did not receive a timeout exception");
    } catch (Exception e) {
      JUnit4Asserts.assertEquals(0, jobDispatcher.dispatchPriorityList.size());
    } finally {
      logger.debug("end testHostsBeingRemovedFromPriorityList");
    }
  }

  @Test
  public void testIgnoreHostsInPriorityList() throws Exception {
    Job testJob = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE_2, TEST_OPERATION, null, null, true, null);
    Job testJob2 = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE, TEST_OPERATION, null, null, true, null);
    jobDispatcher.dispatchPriorityList.put(testJob2.getId(), TEST_HOST);
    JobBarrier barrier = new JobBarrier(null, serviceRegistryJpaImpl, testJob, testJob2);
    launchDispatcherOnce(false);
    try {
      barrier.waitForJobs(JOB_BARRIER_TIMEOUT);
      JUnit4Asserts.fail("Did not receive a timeout exception");
    } catch (Exception e) {
      logger.debug("job1: '{}'", serviceRegistryJpaImpl.getJob(testJob.getId()));
      logger.debug("job2: '{}'", serviceRegistryJpaImpl.getJob(testJob2.getId()));
      for (Long jobId :jobDispatcher.dispatchPriorityList.keySet()) {
        logger.debug("job in priority queue: {}, {}", jobId, jobDispatcher.dispatchPriorityList.get(jobId));
      }
      // Mock http client always returns 503 for this path so it won't be dispatched anyway
      testJob = serviceRegistryJpaImpl.getJob(testJob.getId());
      JUnit4Asserts.assertTrue("First job should not have a processing host",
          StringUtils.isBlank(testJob.getProcessingHost()));
      JUnit4Asserts.assertEquals("First job is queued", Job.Status.QUEUED, testJob.getStatus());

      // Mock http client always returns 204 for this path, but it should not be dispatched
      // because the host is in the dispatchPriorityList
      testJob2 = serviceRegistryJpaImpl.getJob(testJob2.getId());
      JUnit4Asserts.assertTrue("Second job should not have a processing host",
          StringUtils.isBlank(testJob2.getProcessingHost()));
      JUnit4Asserts.assertEquals("Second job is queued", Job.Status.QUEUED, testJob2.getStatus());

      JUnit4Asserts.assertEquals(1, jobDispatcher.dispatchPriorityList.size());
      String blockingHost = jobDispatcher.dispatchPriorityList.get(testJob2.getId());
      JUnit4Asserts.assertEquals(TEST_HOST, blockingHost);
    } finally {
      logger.debug("end testIgnoreHostsInPriorityList");
    }
  }

  private void assertHostloads(Job j, Float a, Float b, Float c) throws Exception {
    // launch the dispatcher and wait for the dispatch to complete before getting the job (the old test slept for
    // 100 ms; the job version is checked now, so an update racing with the dispatcher is refused)
    launchDispatcherOnce(false).get(10, TimeUnit.SECONDS);
    Job k = serviceRegistryJpaImpl.getJob(j.getId());
    k.setStatus(Status.RUNNING);
    serviceRegistryJpaImpl.updateJob(k);
    SystemLoad hostloads = serviceRegistryJpaImpl.db.exec(serviceRegistryJpaImpl.getHostLoadsQuery());
    JUnit4Asserts.assertTrue(String.format("Host load is incorrect, should be %f, is %f", a,
            hostloads.get(TEST_HOST).getCurrentLoad()), hostloads.get(TEST_HOST).getCurrentLoad() - a >= 0.0f);
    JUnit4Asserts.assertTrue(String.format("Host load is incorrect, should be %f, is %f", a,
            hostloads.get(TEST_HOST).getCurrentLoad()), hostloads.get(TEST_HOST).getCurrentLoad() - a < 0.1f);
    JUnit4Asserts.assertTrue(String.format("Host load is incorrect, should be %f, is %f", b,
            hostloads.get(TEST_HOST_OTHER).getCurrentLoad()),
            hostloads.get(TEST_HOST_OTHER).getCurrentLoad() - b >= 0.0f);
    JUnit4Asserts.assertTrue(String.format("Host load is incorrect, should be %f, is %f", b,
            hostloads.get(TEST_HOST_OTHER).getCurrentLoad()),
            hostloads.get(TEST_HOST_OTHER).getCurrentLoad() - b < 0.1f);
    JUnit4Asserts.assertTrue(String.format("Host load is incorrect, should be %f, is %f", c,
            hostloads.get(TEST_HOST_THIRD).getCurrentLoad()),
            hostloads.get(TEST_HOST_THIRD).getCurrentLoad() - c >= 0.0f);
    JUnit4Asserts.assertTrue(String.format("Host load is incorrect, should be %f, is %f", c,
            hostloads.get(TEST_HOST_THIRD).getCurrentLoad()),
            hostloads.get(TEST_HOST_THIRD).getCurrentLoad() - c < 0.1f);
  }

  @Test
  public void testJobDispatchingFairness() throws Exception {
    Job j = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE_FAIRNESS, TEST_OPERATION,
        null, null, true, null, 1.0f);
    assertHostloads(j, 0.0f, 0.0f, 1.0f);
    j = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE_FAIRNESS, TEST_OPERATION,
        null, null, true, null, 1.0f);
    assertHostloads(j, 0.0f, 1.0f, 1.0f);
    j = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE_FAIRNESS, TEST_OPERATION,
        null, null, true, null, 1.0f);
    assertHostloads(j, 1.0f, 1.0f, 1.0f);
    j = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE_FAIRNESS, TEST_OPERATION,
        null, null, true, null, 1.0f);
    assertHostloads(j,1.0f, 1.0f, 2.0f);
    j = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE_FAIRNESS, TEST_OPERATION,
        null, null, true, null, 1.0f);
    assertHostloads(j, 1.0f, 1.0f, 3.0f);
    j = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE_FAIRNESS, TEST_OPERATION,
        null, null, true, null, 1.0f);
    assertHostloads(j, 1.0f, 2.0f, 3.0f);
    j = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE_FAIRNESS, TEST_OPERATION,
        null, null, true, null, 1.0f);
    assertHostloads(j,1.0f, 2.0f, 4.0f);
  }


  @Test
  public void testDispatchingJobsHigherMaxLoad() throws Exception {
    logger.debug("KHD start of testDispatchingJobsHigherMaxLoad");
    Job testJob = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE_FAIRNESS, TEST_OPERATION,
        null, null, true, null, 10.0f);
    JobBarrier barrier = new JobBarrier(null, serviceRegistryJpaImpl, testJob);
    launchDispatcherOnce(false);
    assertThrows(IllegalStateException.class, () -> barrier.waitForJobs(JOB_BARRIER_TIMEOUT));
  }

  @Test
  public void testUpdateJobFailed() throws Exception {
    Job job = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE, TEST_PATH, null, null, true, null, 1.0f);
    job.setStatus(Job.Status.FAILED);
    Job updatedJob = serviceRegistryJpaImpl.updateJob(job);
    JUnit4Asserts.assertNotNull(updatedJob.getDateCompleted());
  }

  @Test
  public void testUpdateJobFinished() throws Exception {
    Job job = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE, TEST_PATH, null, null, true, null, 1.0f);
    job.setStatus(Job.Status.FINISHED);
    Job updatedJob = serviceRegistryJpaImpl.updateJob(job);
    JUnit4Asserts.assertNotNull(updatedJob.getDateCompleted());
    JUnit4Asserts.assertNotNull(updatedJob.getRunTime());
  }

  @Test
  public void testDataFailureDoesNotChangeServiceState() throws Exception {
    serviceRegistryJpaImpl.sanitize(TEST_SERVICE, TEST_HOST);

    Job job = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE, TEST_PATH, null, null, true, null, 1.0f);
    job.setStatus(Job.Status.FAILED, Job.FailureReason.DATA);
    job.setProcessingHost(TEST_HOST);
    serviceRegistryJpaImpl.updateJob(job);

    ServiceRegistration service = serviceRegistryJpaImpl.getServiceRegistration(TEST_SERVICE, TEST_HOST);
    JUnit4Asserts.assertEquals(ServiceState.NORMAL, service.getServiceState());
  }

  @Test
  public void testErrorState() throws Exception {
    // set max attempts to 1
    config.maxAttemptsBeforeErrorState = 1;

    serviceRegistryJpaImpl.sanitize(TEST_SERVICE, TEST_HOST);

    // first job pushes service into warning state
    Job job = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE, TEST_PATH, new ArrayList(
            Arrays.asList("a", "b")), null, true, null, 1.0f);
    job.setStatus(Job.Status.FAILED);
    job.setProcessingHost(TEST_HOST);
    serviceRegistryJpaImpl.updateJob(job);
    ServiceRegistration service = serviceRegistryJpaImpl.getServiceRegistration(TEST_SERVICE, TEST_HOST);
    JUnit4Asserts.assertEquals(ServiceState.WARNING, service.getServiceState());

    // second job takes service to error state
    Job job2 = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE, TEST_PATH, new ArrayList(
            Arrays.asList("a", "b", "c")), null, true, null, 1.0f);
    job2.setStatus(Job.Status.FAILED);
    job2.setProcessingHost(TEST_HOST);
    serviceRegistryJpaImpl.updateJob(job2);
    service = serviceRegistryJpaImpl.getServiceRegistration(TEST_SERVICE, TEST_HOST);
    JUnit4Asserts.assertEquals(ServiceState.ERROR, service.getServiceState());
  }

  @Test
  public void testDisablingErrorState() throws Exception {
    // disable error states
    config.maxAttemptsBeforeErrorState = -1;

    serviceRegistryJpaImpl.sanitize(TEST_SERVICE, TEST_HOST);

    // warning state still works
    Job job = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE, TEST_PATH, new ArrayList(
            Arrays.asList("a", "b")), null, true, null, 1.0f);
    job.setStatus(Job.Status.FAILED);
    job.setProcessingHost(TEST_HOST);
    serviceRegistryJpaImpl.updateJob(job);
    ServiceRegistration service = serviceRegistryJpaImpl.getServiceRegistration(TEST_SERVICE, TEST_HOST);
    JUnit4Asserts.assertEquals(ServiceState.WARNING, service.getServiceState());

    // error state isn't entered
    Job job2 = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE, TEST_PATH, new ArrayList(
            Arrays.asList("a", "b", "c")), null, true, null, 1.0f);
    job2.setStatus(Job.Status.FAILED);
    job2.setProcessingHost(TEST_HOST);
    serviceRegistryJpaImpl.updateJob(job2);
    service = serviceRegistryJpaImpl.getServiceRegistration(TEST_SERVICE, TEST_HOST);
    JUnit4Asserts.assertEquals(ServiceState.WARNING, service.getServiceState());
  }

  @Test
  public void testDisablingErrorStateForService() throws Exception {
    // disable error states for one service
    config.maxAttemptsBeforeErrorState = 1;
    config.noErrorStateServiceTypes = List.of(TEST_SERVICE_2, TEST_SERVICE_3);

    serviceRegistryJpaImpl.sanitize(TEST_SERVICE, TEST_HOST);
    serviceRegistryJpaImpl.sanitize(TEST_SERVICE_2, TEST_HOST);

    // error states still work for other services
    Job job = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE, TEST_PATH, new ArrayList(
            Arrays.asList("a", "b")), null, true, null, 1.0f);
    job.setStatus(Job.Status.FAILED);
    job.setProcessingHost(TEST_HOST);
    serviceRegistryJpaImpl.updateJob(job);
    ServiceRegistration service = serviceRegistryJpaImpl.getServiceRegistration(TEST_SERVICE, TEST_HOST);
    JUnit4Asserts.assertEquals(ServiceState.WARNING, service.getServiceState());

    Job job2 = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE, TEST_PATH, new ArrayList(
            Arrays.asList("a", "b", "c")), null, true, null, 1.0f);
    job2.setStatus(Job.Status.FAILED);
    job2.setProcessingHost(TEST_HOST);
    serviceRegistryJpaImpl.updateJob(job2);
    service = serviceRegistryJpaImpl.getServiceRegistration(TEST_SERVICE, TEST_HOST);
    JUnit4Asserts.assertEquals(ServiceState.ERROR, service.getServiceState());

    // but not for the configured service
    Job job3 = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE_2, TEST_PATH, new ArrayList(
            Arrays.asList("a", "b")), null, true, null, 1.0f);
    job3.setStatus(Job.Status.FAILED);
    job3.setProcessingHost(TEST_HOST);
    serviceRegistryJpaImpl.updateJob(job3);
    ServiceRegistration service2 = serviceRegistryJpaImpl.getServiceRegistration(TEST_SERVICE_2, TEST_HOST);
    JUnit4Asserts.assertEquals(ServiceState.WARNING, service2.getServiceState());

    Job job4 = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE_2, TEST_PATH, new ArrayList(
            Arrays.asList("a", "b", "c")), null, true, null, 1.0f);
    job4.setStatus(Job.Status.FAILED);
    job4.setProcessingHost(TEST_HOST);
    serviceRegistryJpaImpl.updateJob(job4);
    service2 = serviceRegistryJpaImpl.getServiceRegistration(TEST_SERVICE_2, TEST_HOST);
    JUnit4Asserts.assertEquals(ServiceState.WARNING, service2.getServiceState());
  }

  @Test
  public void testCompletedRuntimeDoNotChange() throws Exception {
    Job job = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE, TEST_PATH, null, null, true, null, 1.0f);
    job.setStatus(Job.Status.FINISHED);
    Job updatedJob = serviceRegistryJpaImpl.updateJob(job);
    Date dateCompleted = updatedJob.getDateCompleted();
    Long runTime = updatedJob.getRunTime();
    updatedJob = serviceRegistryJpaImpl.updateJob(updatedJob);
    JUnit4Asserts.assertEquals(dateCompleted, updatedJob.getDateCompleted());
    JUnit4Asserts.assertEquals(runTime, updatedJob.getRunTime());
  }

  @Test
  public void testServiceStatistics() throws Exception {
    config.collectJobStatistics = true;
    Job finished = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE_2, TEST_OPERATION, null, null, false, null);
    finished.setProcessingHost(TEST_HOST);
    finished.setJobType(TEST_SERVICE_2);
    finished.setStatus(Status.RUNNING);
    finished = serviceRegistryJpaImpl.updateJob(finished);
    finished.setStatus(Status.FINISHED);
    serviceRegistryJpaImpl.updateJob(finished);
    Job running = serviceRegistryJpaImpl.createJob(TEST_HOST, TEST_SERVICE_2, TEST_OPERATION, null, null, false, null);
    running.setProcessingHost(TEST_HOST);
    running.setJobType(TEST_SERVICE_2);
    running.setStatus(Status.RUNNING);
    serviceRegistryJpaImpl.updateJob(running);

    var statistics = serviceRegistryJpaImpl.getServiceStatistics().stream()
        .filter(s -> s.getServiceRegistration().getServiceType().equals(TEST_SERVICE_2)).findFirst().orElseThrow();
    assertEquals(1, statistics.getFinishedJobs());
    assertEquals(1, statistics.getRunningJobs());
    assertEquals(0, statistics.getQueuedJobs());
    // all services are listed, also those without jobs
    assertEquals(6, serviceRegistryJpaImpl.getServiceStatistics().size());

    var hostStatistics = serviceRegistryJpaImpl.getHostStatistics();
    long hostId = serviceRegistryJpaImpl.getHostRegistration(TEST_HOST).getId();
    assertEquals(1, hostStatistics.runningJobs(hostId));

    // switched off, only the registrations are listed
    config.collectJobStatistics = false;
    var plain = serviceRegistryJpaImpl.getServiceStatistics().stream()
        .filter(s -> s.getServiceRegistration().getServiceType().equals(TEST_SERVICE_2)).findFirst().orElseThrow();
    assertEquals(0, plain.getFinishedJobs());
  }
}
