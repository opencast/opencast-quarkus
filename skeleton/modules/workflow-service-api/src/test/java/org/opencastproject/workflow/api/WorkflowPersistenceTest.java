package org.opencastproject.workflow.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.mediapackage.MediaPackage;
import org.opencastproject.mediapackage.MediaPackageBuilderFactory;
import org.opencastproject.workflow.api.WorkflowInstance.WorkflowState;
import org.opencastproject.workflow.api.WorkflowOperationInstance.OperationState;

import io.quarkus.test.junit.QuarkusTest;

import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The three workflow entities against the Flyway-created schema on H2 (ADR-0005): mapping validation, round trip,
 * the named queries without the organisation filter and the index-data projection.
 */
@QuarkusTest
class WorkflowPersistenceTest {

  private static final AtomicLong IDS = new AtomicLong(1000);

  @Inject
  EntityManager em;

  private WorkflowInstance workflow(String mediaPackageId, WorkflowState state) throws Exception {
    MediaPackage mp = MediaPackageBuilderFactory.newInstance().newMediaPackageBuilder().createNew();
    var ops = new java.util.ArrayList<WorkflowOperationInstance>();
    var first = new WorkflowOperationInstance("ingest", OperationState.INSTANTIATED);
    first.setConfiguration("a", "1");
    first.setDescription("x".repeat(100_000));
    var second = new WorkflowOperationInstance("encode", OperationState.INSTANTIATED);
    second.setConfiguration("b", "2");
    ops.add(first);
    ops.add(second);
    var config = new TreeMap<>(Map.of("key", "value", "big", "y".repeat(100_000)));
    var instance = new WorkflowInstance(IDS.incrementAndGet(), state, "fast", "Fast", "desc", "admin", "mh_default_org",
        new Date(), null, mp, ops, config, mediaPackageId, "series-1");
    instance.setOperations(ops);
    return instance;
  }

  @Test
  @Transactional
  void roundTripKeepsOperationsInOrderConfigurationsAndInstants() throws Exception {
    var mpId = "mp-" + IDS.incrementAndGet();
    var instance = workflow(mpId, WorkflowState.RUNNING);
    instance.getOperations().get(0).setState(OperationState.RUNNING);
    em.persist(instance);
    em.flush();
    em.clear();

    var loaded = em.find(WorkflowInstance.class, instance.getId());
    assertEquals(WorkflowState.RUNNING, loaded.getState());
    assertEquals("fast", loaded.getTemplate());
    assertNotNull(loaded.getMediaPackage());
    assertEquals(mpId, queryField(instance.getId()));
    assertNull(loaded.getOrganizationId(), "organisation is not persisted (ADR-0005)");
    assertEquals(instance.getDateCreated().toInstant().truncatedTo(ChronoUnit.MILLIS),
        loaded.getDateCreated().toInstant().truncatedTo(ChronoUnit.MILLIS));
    assertNull(loaded.getDateCompleted());
    assertEquals(2, loaded.getConfigurations().size());
    assertEquals(100_000, loaded.getConfiguration("big").length());

    var ops = loaded.getOperations();
    assertEquals(List.of("ingest", "encode"), ops.stream().map(WorkflowOperationInstance::getTemplate).toList());
    assertEquals(OperationState.RUNNING, ops.get(0).getState());
    assertNotNull(ops.get(0).getDateStarted());
    assertEquals(100_000, ops.get(0).getDescription().length());
    assertEquals("1", ops.get(0).getConfiguration("a"));
    assertEquals("2", ops.get(1).getConfiguration("b"));
    assertEquals("ingest", loaded.getCurrentOperation().getTemplate());
  }

  private String queryField(long id) {
    return (String) em.createNativeQuery("select mediapackage_id from oc_workflow where id = :id")
        .setParameter("id", id).getSingleResult();
  }

  @Test
  @Transactional
  void terminatingStateSetsCompletionDate() throws Exception {
    var instance = workflow("mp-" + IDS.incrementAndGet(), WorkflowState.RUNNING);
    em.persist(instance);
    instance.setState(WorkflowState.SUCCEEDED);
    em.flush();
    em.clear();
    var loaded = em.find(WorkflowInstance.class, instance.getId());
    assertNotNull(loaded.getDateCompleted());
    assertFalse(loaded.isActive());
  }

  @Test
  @Transactional
  void namedQueries() throws Exception {
    var mpId = "mp-" + IDS.incrementAndGet();
    var active = workflow(mpId, WorkflowState.PAUSED);
    var done = workflow(mpId, WorkflowState.SUCCEEDED);
    em.persist(active);
    em.persist(done);
    em.flush();

    assertEquals(2, em.createNamedQuery("Workflow.byMediaPackage", WorkflowInstance.class)
        .setParameter("mediaPackageId", mpId).getResultList().size());
    assertEquals(1L, activeCount("Workflow.countActiveByMediaPackage", "mediaPackageId", mpId));
    assertEquals(1, em.createNamedQuery("Workflow.byMediaPackageAndActive", WorkflowInstance.class)
        .setParameter("mediaPackageId", mpId).setParameter("stateInstantiated", WorkflowState.INSTANTIATED)
        .setParameter("statePaused", WorkflowState.PAUSED).setParameter("stateRunning", WorkflowState.RUNNING)
        .setParameter("stateFailing", WorkflowState.FAILING).getResultList().size());
    assertEquals(active.getId(), em.createNamedQuery("Workflow.workflowById", WorkflowInstance.class)
        .setParameter("workflowId", active.getId()).getSingleResult().getId());
    assertTrue(em.createNamedQuery("Workflow.findAll", WorkflowInstance.class).getResultList().size() >= 2);
    assertTrue(em.createNamedQuery("Workflow.getCount", Long.class)
        .setParameter("state", WorkflowState.SUCCEEDED).getSingleResult() >= 1);
  }

  private long activeCount(String query, String param, Object value) {
    return em.createNamedQuery(query, Long.class).setParameter(param, value)
        .setParameter("stateInstantiated", WorkflowState.INSTANTIATED).setParameter("statePaused", WorkflowState.PAUSED)
        .setParameter("stateRunning", WorkflowState.RUNNING).setParameter("stateFailing", WorkflowState.FAILING)
        .getSingleResult();
  }

  @Test
  @Transactional
  void cleanupQueryAndNullStateCount() throws Exception {
    var old = workflow("mp-" + IDS.incrementAndGet(), WorkflowState.FAILED);
    em.persist(old);
    em.flush();
    var cutoff = Instant.now().plus(1, ChronoUnit.DAYS);
    assertTrue(em.createNamedQuery("Workflow.toCleanup", WorkflowInstance.class)
        .setParameter("state", WorkflowState.FAILED).setParameter("dateCreated", cutoff).getResultList()
        .contains(old));
    assertTrue(em.createNamedQuery("Workflow.toCleanup", WorkflowInstance.class)
        .setParameter("state", WorkflowState.FAILED).setParameter("dateCreated", Instant.EPOCH).getResultList()
        .isEmpty());
    long all = em.createNamedQuery("Workflow.getCount", Long.class).setParameter("state", null).getSingleResult();
    assertTrue(all >= 1);
  }

  @Test
  @Transactional
  void indexDataProjection() throws Exception {
    var instance = workflow("mp-" + IDS.incrementAndGet(), WorkflowState.RUNNING);
    em.persist(instance);
    em.flush();
    em.clear();
    @SuppressWarnings("unchecked")
    List<WorkflowIndexData> data = em.createNamedQuery("WorkflowIndexData.getAll").getResultList();
    var mine = data.stream().filter(d -> d.getId() == instance.getId()).findFirst().orElseThrow();
    assertEquals(WorkflowState.RUNNING.ordinal(), mine.getState());
    assertEquals("fast", mine.getTemplate());
    assertNull(mine.getOrganizationId());
  }

  @Test
  @Transactional
  void operationIdsComeFromTheSequence() throws Exception {
    Set<Long> ids = new HashSet<>();
    for (int i = 0; i < 30; i++) { // 60 operations: more than one allocation block of 50
      var instance = workflow("mp-" + IDS.incrementAndGet(), WorkflowState.INSTANTIATED);
      em.persist(instance);
      em.flush();
      for (var op : instance.getOperations()) {
        var id = (Long) em.getEntityManagerFactory().getPersistenceUnitUtil().getIdentifier(op);
        assertTrue(ids.add(id));
      }
    }
    assertEquals(60, ids.size());
  }
}
