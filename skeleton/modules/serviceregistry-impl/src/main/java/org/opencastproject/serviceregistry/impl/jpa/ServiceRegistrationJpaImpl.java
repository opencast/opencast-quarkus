package org.opencastproject.serviceregistry.impl.jpa;


import jakarta.persistence.Access;
import jakarta.persistence.AccessType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.NamedQueries;
import jakarta.persistence.NamedQuery;
import jakarta.persistence.PostLoad;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.UniqueConstraint;

import org.opencastproject.serviceregistry.api.ServiceRegistration;
import org.opencastproject.serviceregistry.api.ServiceState;

import org.jboss.logging.Logger;

import java.time.Instant;
import java.util.Date;

/**
 * A service on a host. The interface still has {@link Date} accessors, so the {@link Instant} fields are read through
 * {@link #getOnlineFromInstant()} and {@link #getStateChangedInstant()}.
 */
@Entity(name = "ServiceRegistration")
@Access(AccessType.FIELD)
@Table(
    name = "oc_service_registration",
    indexes = {
        @Index(name = "IX_oc_service_registration_service_type", columnList = ("service_type")),
        @Index(name = "IX_oc_service_registration_service_state", columnList = ("service_state")),
        @Index(name = "IX_oc_service_registration_active", columnList = ("active")),
        @Index(name = "IX_oc_service_registration_host_registration", columnList = ("host_registration")),
    },
    uniqueConstraints = @UniqueConstraint(
        name = "UNQ_oc_service_registration",
        columnNames = { "host_registration", "service_type" }
    )
)
@NamedQueries({
    @NamedQuery(
        name = "ServiceRegistration.statistics",
        query = "SELECT job.processorServiceRegistrationFK as serviceRegistration, job.status, "
            + "count(job.status) as numJobs, "
            + "avg(job.queueTime) as meanQueue, "
            + "avg(job.runTime) as meanRun FROM Job job "
            + "where job.dateCreated >= :minDateCreated and job.dateCreated <= :maxDateCreated "
            + "group by job.processorServiceRegistrationFK, job.status"
    ),
    @NamedQuery(
        name = "ServiceRegistration.hostloads",
        query = "SELECT job.processorServiceRegistration.hostRegistration.baseUrl as host, "
            + "job.status, sum(job.jobLoad), job.processorServiceRegistration.hostRegistration.maxLoad "
            + "FROM Job job "
            + "WHERE job.processorServiceRegistration.online=true "
            + "and job.processorServiceRegistration.active=true "
            + "and job.processorServiceRegistration.hostRegistration.maintenanceMode=false "
            + "AND job.status in :statuses "
            + "AND job.creatorServiceRegistration.serviceType != :workflow_type "
            + "GROUP BY job.processorServiceRegistration.hostRegistration.baseUrl, "
            + "job.status, job.processorServiceRegistration.hostRegistration.maxLoad"
    ),
    @NamedQuery(
        name = "ServiceRegistration.getRegistration",
        query = "SELECT r from ServiceRegistration r "
            + "where r.hostRegistration.baseUrl = :host and r.serviceType = :serviceType"
    ),
    @NamedQuery(
        name = "ServiceRegistration.getAll",
        query = "SELECT rh FROM ServiceRegistration rh WHERE rh.hostRegistration.active = true"
    ),
    @NamedQuery(
        name = "ServiceRegistration.getAllOnline",
        query = "SELECT rh FROM ServiceRegistration rh "
            + "WHERE rh.hostRegistration.online=true AND rh.hostRegistration.active = true"
    ),
    @NamedQuery(
        name = "ServiceRegistration.getByHost",
        query = "SELECT rh FROM ServiceRegistration rh "
        + "where rh.hostRegistration.baseUrl=:host AND rh.hostRegistration.active = true"
    ),
    @NamedQuery(
        name = "ServiceRegistration.getByType",
        query = "SELECT rh FROM ServiceRegistration rh "
        + "where rh.serviceType=:serviceType AND rh.hostRegistration.active = true"
    ),
    @NamedQuery(
        name = "ServiceRegistration.relatedservices.warning_error",
        query = "SELECT rh FROM ServiceRegistration rh "
        + "WHERE rh.serviceType = :serviceType AND (rh.serviceState = 1 OR rh.serviceState = 2)"
    ),
    @NamedQuery(
        name = "ServiceRegistration.relatedservices.warning",
        query = "SELECT rh FROM ServiceRegistration rh "
        + "WHERE rh.serviceType = :serviceType AND rh.serviceState = 1"
    ),
})
public class ServiceRegistrationJpaImpl implements ServiceRegistration {

  private static final Logger logger = Logger.getLogger(ServiceRegistrationJpaImpl.class);

  @Id
  @Column(name = "id")
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "oc_service_registration_seq")
  @SequenceGenerator(name = "oc_service_registration_seq", sequenceName = "oc_service_registration_seq",
      allocationSize = 50)
  private Long id;

  @Column(name = "online_from")
  private Instant onlineFrom = Instant.now();

  @Column(name = "service_type", nullable = false, length = 255)
  private String serviceType;

  @ManyToOne
  @JoinColumn(name = "host_registration")
  private HostRegistrationJpaImpl hostRegistration;

  @Column(name = "path", nullable = false, length = 255)
  private String path;

  @Column(name = "service_state", nullable = false)
  private int serviceState = ServiceState.NORMAL.ordinal();

  @Column(name = "state_changed")
  private Instant stateChanged = Instant.now();

  @Column(name = "warning_state_trigger")
  private int warningStateTrigger;

  @Column(name = "error_state_trigger")
  private int errorStateTrigger;

  @Column(name = "active", nullable = false)
  private boolean active = true;

  @Column(name = "online", nullable = false)
  private boolean online = true;

  @Column(name = "job_producer", nullable = false)
  private boolean isJobProducer;

  @Transient
  private boolean maintenanceMode = false;

  @Transient
  private String host;

  public ServiceRegistrationJpaImpl() {
  }

  public ServiceRegistrationJpaImpl(HostRegistrationJpaImpl hostRegistration, String serviceType, String path,
      boolean jobProducer) {
    this.hostRegistration = hostRegistration;
    this.host = hostRegistration.getBaseUrl();
    this.serviceType = serviceType;
    this.path = path;
    this.isJobProducer = jobProducer;
  }

  public Long getId() {
    return id;
  }

  public void setId(Long id) {
    this.id = id;
  }

  @Override
  public Date getOnlineFrom() {
    return Date.from(onlineFrom);
  }

  public Instant getOnlineFromInstant() {
    return onlineFrom;
  }

  public void setOnlineFrom(Instant onlineFrom) {
    this.onlineFrom = onlineFrom;
  }

  @Override
  public String getServiceType() {
    return serviceType;
  }

  @Override
  public String getPath() {
    return path;
  }

  public void setPath(String path) {
    this.path = path;
  }

  @Override
  public ServiceState getServiceState() {
    return ServiceState.values()[serviceState];
  }

  public void setServiceState(ServiceState serviceState) {
    this.serviceState = serviceState.ordinal();
  }

  public void setServiceState(ServiceState state, int triggerJobSignature) {
    setServiceState(state);
    setStateChanged(Instant.now());
    if (state == ServiceState.WARNING) {
      setWarningStateTrigger(triggerJobSignature);
    } else if (state == ServiceState.ERROR) {
      setErrorStateTrigger(triggerJobSignature);
    }
  }

  @Override
  public Date getStateChanged() {
    return Date.from(stateChanged);
  }

  public Instant getStateChangedInstant() {
    return stateChanged;
  }

  public void setStateChanged(Instant stateChanged) {
    this.stateChanged = stateChanged;
  }

  @Override
  public int getWarningStateTrigger() {
    return warningStateTrigger;
  }

  public void setWarningStateTrigger(int warningStateTrigger) {
    this.warningStateTrigger = warningStateTrigger;
  }

  @Override
  public int getErrorStateTrigger() {
    return errorStateTrigger;
  }

  public void setErrorStateTrigger(int errorStateTrigger) {
    this.errorStateTrigger = errorStateTrigger;
  }

  @Override
  public boolean isActive() {
    return active;
  }

  public void setActive(boolean isActive) {
    this.active = isActive;
  }

  @Override
  public boolean isOnline() {
    return online;
  }

  public void setOnline(boolean online) {
    if (online && !isOnline()) {
      setOnlineFrom(Instant.now());
    }
    this.online = online;
  }

  @Override
  public boolean isJobProducer() {
    return isJobProducer;
  }

  public void setJobProducer(boolean isJobProducer) {
    this.isJobProducer = isJobProducer;
  }

  @Override
  public boolean isInMaintenanceMode() {
    return maintenanceMode;
  }

  @Override
  public String getHost() {
    return host;
  }

  public HostRegistrationJpaImpl getHostRegistration() {
    return hostRegistration;
  }

  public void setHostRegistration(HostRegistrationJpaImpl hostRegistration) {
    this.hostRegistration = hostRegistration;
  }

  @PostLoad
  public void postLoad() {
    if (hostRegistration == null) {
      logger.warn("host registration is null");
    } else {
      host = hostRegistration.getBaseUrl();
      maintenanceMode = hostRegistration.isMaintenanceMode();
      if (!hostRegistration.isOnline()) {
        online = false;
      }
      if (!hostRegistration.isActive()) {
        active = false;
      }
    }
  }

  @Override
  public int hashCode() {
    return toString().hashCode();
  }

  @Override
  public boolean equals(Object obj) {
    if (!(obj instanceof ServiceRegistrationJpaImpl other)) {
      return false;
    }
    return getHost().equals(other.getHost()) && getServiceType().equals(other.getServiceType());
  }

  @Override
  public String toString() {
    return getServiceType() + "@" + getHost();
  }
}
