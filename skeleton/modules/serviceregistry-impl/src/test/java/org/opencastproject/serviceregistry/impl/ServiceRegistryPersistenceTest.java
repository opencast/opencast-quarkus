package org.opencastproject.serviceregistry.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.job.api.Job.Status;
import org.opencastproject.persistence.DBSessionFactory;
import org.opencastproject.serviceregistry.api.ServiceState;
import org.opencastproject.serviceregistry.impl.jpa.DispatchLockJpaImpl;
import org.opencastproject.serviceregistry.impl.jpa.HostRegistrationJpaImpl;
import org.opencastproject.serviceregistry.impl.jpa.IncidentDto;
import org.opencastproject.serviceregistry.impl.jpa.IncidentTextDto;
import org.opencastproject.serviceregistry.impl.jpa.JpaJob;
import org.opencastproject.serviceregistry.impl.jpa.ServiceRegistrationJpaImpl;

import io.quarkus.test.junit.QuarkusTest;

import jakarta.inject.Inject;
import jakarta.persistence.Query;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Service registry persistence on the default database (H2). {@link ServiceRegistryPersistencePostgresTest} runs the
 * very same tests against PostgreSQL.
 */
@QuarkusTest
class ServiceRegistryPersistenceTest {

  @Inject
  ServiceRegistryRepository repo;
  @Inject
  DBSessionFactory sessions;

  @BeforeEach
  void freeTheLease() {
    // the tests of the other classes share the database of the application and may hold the dispatcher lease
    RegistryFixture.releaseDispatchLease(sessions);
  }

  private HostRegistrationJpaImpl host() {
    return repo.saveHost(new HostRegistrationJpaImpl("http://" + UUID.randomUUID() + ":8080", "10.0.0.1", "node",
        8L << 30, 8, 8.0f, true, false));
  }

  @Test
  void hostAndServiceRoundTrip() {
    var host = host();
    assertTrue(host.getId() > 0);
    var service = repo.saveService(new ServiceRegistrationJpaImpl(host, "org.opencastproject.test", "/test", true));
    assertNotEquals(null, service.getId());

    var loaded = repo.findService(host.getBaseUrl(), "org.opencastproject.test").orElseThrow();
    assertEquals(service.getId(), loaded.getId());
    assertEquals(host.getBaseUrl(), loaded.getHost());          // set in @PostLoad
    assertEquals(ServiceState.NORMAL, loaded.getServiceState());
    assertTrue(loaded.isJobProducer());
    assertEquals(host.getBaseUrl(), repo.findHost(host.getBaseUrl()).orElseThrow().getBaseUrl());
    assertEquals(1, repo.servicesByType("org.opencastproject.test").stream()
        .filter(s -> s.getHost().equals(host.getBaseUrl())).count());
  }

  @Test
  void idsComeFromSequencesAndAreUnique() {
    Set<Long> ids = new HashSet<>();
    for (int i = 0; i < 120; i++) { // more than one allocation block (50) of the pooled optimizer
      assertTrue(ids.add(host().getId()));
    }
  }

  @Test
  void jobWithArgumentsPayloadAndHierarchy() {
    var host = host();
    var service = repo.saveService(new ServiceRegistrationJpaImpl(host, "org.opencastproject.jobs", "/jobs", true));
    var created = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    var bigPayload = "x".repeat(200_000);

    var root = new JpaJob("admin", service, "root-op", List.of("a", "b", "c"), bigPayload, true, 2.5f);
    root.setDateCreated(created);
    root = repo.saveJob(root);
    var child = new JpaJob("admin", service, "child-op", new ArrayList<>(), null, true, 1f);
    child.setParentJob(root);
    child.setRootJob(root);
    child.setStatus(Status.QUEUED);
    final var savedChild = repo.saveJob(child);

    var loadedRoot = repo.findJob(root.getId()).orElseThrow();
    assertEquals(List.of("a", "b", "c"), loadedRoot.getArguments());
    assertEquals(bigPayload, loadedRoot.getPayload());
    assertEquals(created, loadedRoot.getDateCreated());
    assertEquals(Status.INSTANTIATED, loadedRoot.getStatus());
    assertEquals(host.getBaseUrl(), loadedRoot.getCreatedHost());
    assertEquals(2.5f, loadedRoot.getJobLoad());

    var loadedChild = repo.findJob(savedChild.getId()).orElseThrow();
    assertEquals(root.getId(), loadedChild.getParentJobId());
    assertEquals(root.getId(), loadedChild.getRootJobId());
    assertEquals(List.of(savedChild.getId()), repo.childrenOf(root.getId()).stream().map(JpaJob::getId).toList());
    assertTrue(repo.jobsWithStatus(List.of(Status.QUEUED)).stream().anyMatch(j -> j.getId().equals(savedChild.getId())));

    // optimistic locking: @Version is incremented on every update
    var v0 = loadedChild.getVersion();
    loadedChild.setStatus(Status.RUNNING);
    assertEquals(v0 + 1, repo.saveJob(loadedChild).getVersion());
  }

  @Test
  void dispatchLeaseElectsOneNode() {
    var db = sessions.createSession();
    // the migration seeded the singleton row
    assertTrue(db.exec(em -> em.find(DispatchLockJpaImpl.class, DispatchLockJpaImpl.SINGLETON_ID)) != null);

    var a = new DispatchLeaseManager(db, "node-a-" + UUID.randomUUID(), 60);
    var b = new DispatchLeaseManager(db, "node-b-" + UUID.randomUUID(), 60);
    a.release();
    b.release();
    // an expired lease can be taken; the holder can renew; another node cannot take a live lease
    var expired = new DispatchLeaseManager(db, "expired", -10);
    assertTrue(expired.tryAcquireOrRenew() || a.tryAcquireOrRenew());
    expired.release();
    assertTrue(a.tryAcquireOrRenew());
    assertTrue(a.tryAcquireOrRenew());
    assertFalse(b.tryAcquireOrRenew());
    a.release();
    assertTrue(b.tryAcquireOrRenew());
    b.release();
  }

  @Test
  void incidentsAreStored() {
    var db = sessions.createSession();
    var now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    db.execTx(em -> {
      em.persist(IncidentDto.mk(4711L, now, "code.x", 1, "{\"a\":\"b\"}", "{}"));
      em.persist(IncidentTextDto.mk("code.x." + UUID.randomUUID(), "text"));
      return null;
    });
    var found = db.exec(em -> em.createNamedQuery("Incident.findByJobId", IncidentDto.class)
        .setParameter("jobId", 4711L).getResultList());
    assertFalse(found.isEmpty());
    assertEquals(now, found.get(0).getTimestamp());
    assertEquals("{\"a\":\"b\"}", found.get(0).getParameters());
    assertFalse(db.exec(em -> em.createNamedQuery("IncidentText.findAll", IncidentTextDto.class).getResultList())
        .isEmpty());
  }

  /** Hibernate parses all named queries at startup; this executes every one of them with plausible parameters. */
  @Test
  void everyNamedQueryExecutes() {
    var host = host();
    var service = repo.saveService(new ServiceRegistrationJpaImpl(host, "org.opencastproject.q", "/q", true));
    repo.saveJob(new JpaJob("admin", service, "q-op", List.of("1"), "p", true, 1f));

    var db = sessions.createSession();
    var queryNames = List.of(
        "HostRegistration.getMaxLoad", "HostRegistration.getMaxLoadByHostName", "HostRegistration.byHostName",
        "HostRegistration.jobStatistics", "HostRegistration.getAll",
        "ServiceRegistration.statistics", "ServiceRegistration.hostloads", "ServiceRegistration.getRegistration",
        "ServiceRegistration.getAll", "ServiceRegistration.getAllOnline", "ServiceRegistration.getByHost",
        "ServiceRegistration.getByType", "ServiceRegistration.relatedservices.warning_error",
        "ServiceRegistration.relatedservices.warning",
        "Job", "Job.type", "Job.status", "Job.statuses", "Job.all", "Job.dispatchable.status",
        "Job.dispatchable.status.idfilter", "Job.undispatchable.status", "Job.payload", "Job.processinghost.status",
        "Job.root.children", "Job.children", "Job.withoutParent", "Job.avgOperation", "Job.count", "Job.count.all",
        "Job.count.nullType", "Job.count.nullStatus", "Job.countByHost", "Job.countByHost.nullType",
        "Job.countByOperation", "Job.countByOperationOnly", "Job.fullMonty", "Job.count.history.failed",
        "Job.countPerHostService", "Incident.findByJobId", "IncidentText.findAll");
    for (var name : queryNames) {
      db.exec(em -> {
        Query q = em.createNamedQuery(name);
        for (var p : q.getParameters()) {
          q.setParameter(p.getName(), switch (p.getName()) {
            case "status" -> name.equals("HostRegistration.jobStatistics") ? List.of(1, 2) : 1;
            case "statuses", "jobids" -> List.of(1, 2);
            case "serviceType", "workflow_type", "host", "operation" -> "x";
            case "id" -> 1L;
            case "jobId" -> 1L;
            case "minDateCreated", "maxDateCreated" -> Instant.now();
            default -> throw new IllegalStateException("unknown parameter " + p.getName() + " in " + name);
          });
        }
        q.getResultList();
        return null;
      });
    }
  }
}
