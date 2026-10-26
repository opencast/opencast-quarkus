package org.opencastproject.serviceregistry.impl;

import org.opencastproject.persistence.DBSession;
import org.opencastproject.persistence.DBSessionFactory;
import org.opencastproject.serviceregistry.impl.jpa.HostRegistrationJpaImpl;
import org.opencastproject.serviceregistry.impl.jpa.JpaJob;
import org.opencastproject.serviceregistry.impl.jpa.ServiceRegistrationJpaImpl;
import org.opencastproject.serviceregistry.tmp.JobStatus;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Data access of the service registry, on top of the session seam. This is the first slice of what
 * {@code ServiceRegistryJpaImpl} does with the database; the registry logic itself (dispatching, load, REST) is not
 * ported here, see the P0-8 report.
 */
@ApplicationScoped
public class ServiceRegistryRepository {

  private final DBSession db;

  @Inject
  public ServiceRegistryRepository(DBSessionFactory sessions) {
    this.db = sessions.createSession();
  }

  public HostRegistrationJpaImpl saveHost(HostRegistrationJpaImpl host) {
    return db.execTx(em -> em.merge(host));
  }

  public Optional<HostRegistrationJpaImpl> findHost(String baseUrl) {
    return db.exec(em -> em.createNamedQuery("HostRegistration.byHostName", HostRegistrationJpaImpl.class)
        .setParameter("host", baseUrl).getResultStream().findFirst());
  }

  public List<HostRegistrationJpaImpl> activeHosts() {
    return db.exec(em -> em.createNamedQuery("HostRegistration.getAll", HostRegistrationJpaImpl.class)
        .getResultList());
  }

  public ServiceRegistrationJpaImpl saveService(ServiceRegistrationJpaImpl service) {
    return db.execTx(em -> em.merge(service));
  }

  public Optional<ServiceRegistrationJpaImpl> findService(String host, String serviceType) {
    return db.exec(em -> em.createNamedQuery("ServiceRegistration.getRegistration", ServiceRegistrationJpaImpl.class)
        .setParameter("host", host).setParameter("serviceType", serviceType).getResultStream().findFirst());
  }

  public List<ServiceRegistrationJpaImpl> servicesByType(String serviceType) {
    return db.exec(em -> em.createNamedQuery("ServiceRegistration.getByType", ServiceRegistrationJpaImpl.class)
        .setParameter("serviceType", serviceType).getResultList());
  }

  public JpaJob saveJob(JpaJob job) {
    return db.execTx(em -> em.merge(job));
  }

  public Optional<JpaJob> findJob(long id) {
    return db.exec(em -> Optional.ofNullable(em.find(JpaJob.class, id)));
  }

  public List<JpaJob> jobsWithStatus(Collection<JobStatus> statuses) {
    var ordinals = statuses.stream().map(Enum::ordinal).toList();
    return db.exec(em -> em.createNamedQuery("Job.statuses", JpaJob.class)
        .setParameter("statuses", ordinals).getResultList());
  }

  public List<JpaJob> childrenOf(long parentId) {
    return db.exec(em -> em.createNamedQuery("Job.children", JpaJob.class)
        .setParameter("id", parentId).getResultList());
  }
}
