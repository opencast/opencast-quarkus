package org.opencastproject.serviceregistry.impl.jpa;

import org.opencastproject.serviceregistry.tmp.JobStatus;

import jakarta.persistence.Access;
import jakarta.persistence.AccessType;
import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.NamedQueries;
import jakarta.persistence.NamedQuery;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.PostLoad;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;

import org.jboss.logging.Logger;

import java.time.Instant;
import java.util.List;

/**
 * A job in the queue. TEMPORARY: the conversion from and to {@code Job} / {@code JobImpl} (of {@code common}) and the
 * {@code FailureReason} / {@code URI} transients are left out until {@code common} exists. The organisation column
 * and the two named queries grouping by organisation are dropped (ADR-0005).
 */
@Entity(name = "Job")
@Access(AccessType.FIELD)
@Table(name = "oc_job", indexes = {
    @Index(name = "IX_oc_job_parent", columnList = ("parent")),
    @Index(name = "IX_oc_job_root", columnList = ("root")),
    @Index(name = "IX_oc_job_creator_service", columnList = ("creator_service")),
    @Index(name = "IX_oc_job_processor_service", columnList = ("processor_service")),
    @Index(name = "IX_oc_job_status", columnList = ("status")),
    @Index(name = "IX_oc_job_date_created", columnList = ("date_created")),
    @Index(name = "IX_oc_job_date_completed", columnList = ("date_completed")),
    @Index(name = "IX_oc_job_dispatchable", columnList = ("dispatchable")),
    @Index(name = "IX_oc_job_operation", columnList = ("operation")) })
@NamedQueries({
    @NamedQuery(name = "Job", query = "SELECT j FROM Job j "
        + "where j.status = :status and j.creatorServiceRegistration.serviceType = :serviceType "
        + "order by j.dateCreated"),
    @NamedQuery(name = "Job.type", query = "SELECT j FROM Job j "
        + "where j.creatorServiceRegistration.serviceType = :serviceType order by j.dateCreated"),
    @NamedQuery(name = "Job.status", query = "SELECT j FROM Job j "
        + "where j.status = :status order by j.dateCreated"),
    @NamedQuery(name = "Job.statuses", query = "SELECT j FROM Job j "
        + "where j.status in :statuses order by j.dateCreated"),
    @NamedQuery(name = "Job.all", query = "SELECT j FROM Job j order by j.dateCreated"),
    @NamedQuery(name = "Job.dispatchable.status", query = "SELECT j FROM Job j where j.dispatchable = true and "
        + "j.status in :statuses order by j.dateCreated"),
    @NamedQuery(name = "Job.dispatchable.status.idfilter", query = "SELECT j.id FROM Job j "
        + "WHERE j.dispatchable = true AND j.status IN :statuses AND j.id IN :jobids ORDER BY j.dateCreated"),
    @NamedQuery(name = "Job.undispatchable.status", query = "SELECT j FROM Job j where j.dispatchable = false and "
        + "j.status in :statuses order by j.dateCreated"),
    @NamedQuery(name = "Job.payload", query = "SELECT j.payload FROM Job j where j.operation = :operation "
        + "order by j.dateCreated"),
    @NamedQuery(name = "Job.processinghost.status", query = "SELECT j FROM Job j "
        + "where j.status in :statuses and j.processorServiceRegistration is not null and "
        + "j.processorServiceRegistration.serviceType = :serviceType and "
        + "j.processorServiceRegistration.hostRegistration.baseUrl = :host order by j.dateCreated"),
    @NamedQuery(name = "Job.root.children", query = "SELECT j FROM Job j "
        + "WHERE j.rootJob.id = :id ORDER BY j.dateCreated"),
    @NamedQuery(name = "Job.children", query = "SELECT j FROM Job j "
        + "WHERE j.parentJob.id = :id ORDER BY j.dateCreated"),
    @NamedQuery(name = "Job.withoutParent", query = "SELECT j FROM Job j WHERE j.parentJob IS NULL"),
    @NamedQuery(name = "Job.avgOperation", query = "SELECT j.operation, AVG(j.runTime), AVG(j.queueTime) "
        + "FROM Job j GROUP BY j.operation"),

    // Job count queries
    @NamedQuery(name = "Job.count", query = "SELECT COUNT(j) FROM Job j "
        + "where j.status = :status and j.creatorServiceRegistration.serviceType = :serviceType"),
    @NamedQuery(name = "Job.count.all", query = "SELECT COUNT(j) FROM Job j"),
    @NamedQuery(name = "Job.count.nullType", query = "SELECT COUNT(j) FROM Job j where j.status = :status"),
    @NamedQuery(name = "Job.count.nullStatus", query = "SELECT COUNT(j) FROM Job j "
        + "where j.creatorServiceRegistration.serviceType = :serviceType"),
    @NamedQuery(name = "Job.countByHost", query = "SELECT COUNT(j) FROM Job j "
        + "where j.status = :status and j.processorServiceRegistration is not null and "
        + "j.processorServiceRegistration.serviceType = :serviceType and "
        + "j.creatorServiceRegistration.hostRegistration.baseUrl = :host"),
    @NamedQuery(name = "Job.countByHost.nullType", query = "SELECT COUNT(j) FROM Job j "
        + "where j.status = :status and j.processorServiceRegistration is not null and "
        + "j.creatorServiceRegistration.hostRegistration.baseUrl = :host"),
    @NamedQuery(name = "Job.countByOperation", query = "SELECT COUNT(j) FROM Job j "
        + "where j.status = :status and j.operation = :operation and "
        + "j.creatorServiceRegistration.serviceType = :serviceType"),
    @NamedQuery(name = "Job.countByOperationOnly", query = "SELECT COUNT(j) FROM Job j "
        + "where j.operation = :operation"),
    @NamedQuery(name = "Job.fullMonty", query = "SELECT COUNT(j) FROM Job j "
        + "where j.status = :status and j.operation = :operation "
        + "and j.processorServiceRegistration is not null and "
        + "j.processorServiceRegistration.serviceType = :serviceType and "
        + "j.creatorServiceRegistration.hostRegistration.baseUrl = :host"),
    @NamedQuery(name = "Job.count.history.failed", query = "SELECT COUNT(j) FROM Job j "
        + "WHERE j.status = 4 AND j.processorServiceRegistration IS NOT NULL "
        + "AND j.processorServiceRegistration.serviceType = :serviceType "
        + "AND j.processorServiceRegistration.hostRegistration.baseUrl = :host "
        + "AND j.dateCompleted >= j.processorServiceRegistration.stateChanged"),
    @NamedQuery(name = "Job.countPerHostService", query = "SELECT h.baseUrl, s.serviceType, j.status, count(j) "
        + "FROM Job j, ServiceRegistration s, HostRegistration h "
        + "WHERE ((j.processorServiceRegistration IS NOT NULL AND j.processorServiceRegistration = s) "
        + "OR (j.creatorServiceRegistration IS NOT NULL AND j.creatorServiceRegistration = s)) "
        + "AND s.hostRegistration = h GROUP BY h.baseUrl, s.serviceType, j.status")
})
public class JpaJob {

  private static final Logger logger = Logger.getLogger(JpaJob.class);

  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "oc_job_seq")
  @SequenceGenerator(name = "oc_job_seq", sequenceName = "oc_job_seq", allocationSize = 50)
  @Column(name = "id")
  private Long id;

  @Column(name = "creator", nullable = false, length = 255)
  private String creator;

  @Version
  @Column(name = "instance_version")
  private long version;

  @Column(name = "status")
  private int status;

  @Column(name = "operation", length = 128)
  private String operation;

  @ElementCollection(fetch = FetchType.EAGER)
  @OrderColumn(name = "argument_index")
  @CollectionTable(name = "oc_job_argument",
      joinColumns = @JoinColumn(name = "job_id", referencedColumnName = "id", nullable = false),
      indexes = {
          @Index(name = "IX_oc_job_argument_job_id", columnList = ("job_id")),
      }
  )
  @Column(name = "argument", length = 2147483647)
  private List<String> arguments;

  @Column(name = "date_completed")
  private Instant dateCompleted;

  @Column(name = "date_created")
  private Instant dateCreated;

  @Column(name = "date_started")
  private Instant dateStarted;

  @Column(name = "queue_time")
  private Long queueTime = 0L;

  @Column(name = "run_time")
  private Long runTime = 0L;

  // Was LAZY; EclipseLink ignores that for basic attributes, Hibernate (enhanced by Quarkus) would honour it and
  // fail on access outside the session. Kept eager to preserve the effective behaviour.
  @Column(name = "payload", length = 16777215)
  private String payload;

  @Column(name = "dispatchable")
  private boolean dispatchable = true;

  @Column(name = "job_load", nullable = false)
  private Float jobLoad = 1F;

  @ManyToOne
  @JoinColumn(name = "creator_service")
  private ServiceRegistrationJpaImpl creatorServiceRegistration;

  @ManyToOne
  @JoinColumn(name = "processor_service")
  private ServiceRegistrationJpaImpl processorServiceRegistration;

  @Column(name = "processor_service", updatable = false, insertable = false)
  private Long processorServiceRegistrationFK;

  /** Was an unannotated field in the old mapping (implicitly a one-to-one); it is many jobs to one parent. */
  @ManyToOne
  @JoinColumn(name = "parent", referencedColumnName = "id", nullable = true)
  private JpaJob parentJob = null;

  /** Was a one-to-one in the old mapping; many jobs share one root. */
  @ManyToOne(fetch = FetchType.LAZY, optional = true)
  @JoinColumn(name = "root", referencedColumnName = "id", nullable = true)
  private JpaJob rootJob = null;

  @OneToMany(mappedBy = "parentJob", fetch = FetchType.LAZY, cascade = { CascadeType.PERSIST, CascadeType.REFRESH,
          CascadeType.MERGE })
  private List<JpaJob> childJobs;

  @Transient
  private String createdHost;

  @Transient
  private String processingHost;

  @Transient
  private Long parentJobId = null;

  @Transient
  private Long rootJobId = null;

  @Transient
  private String jobType;

  public JpaJob() {
  }

  public JpaJob(String creator, ServiceRegistrationJpaImpl creatingService, String operation,
      List<String> arguments, String payload, boolean dispatchable, float load) {
    this.creator = creator;
    this.creatorServiceRegistration = creatingService;
    this.jobType = creatingService.getServiceType();
    this.operation = operation;
    this.arguments = arguments;
    this.payload = payload;
    this.dispatchable = dispatchable;
    this.jobLoad = load;
    this.status = JobStatus.INSTANTIATED.ordinal();
  }

  @PostLoad
  public void postLoad() {
    if (creatorServiceRegistration == null) {
      logger.warnf("creator service registration for job '%s' is null", id);
    } else {
      this.createdHost = creatorServiceRegistration.getHost();
      this.jobType = creatorServiceRegistration.getServiceType();
    }

    if (processorServiceRegistration == null) {
      logger.debugf("processor service registration for job '%s' is null", id);
    } else {
      this.processingHost = processorServiceRegistration.getHost();
      this.jobType = processorServiceRegistration.getServiceType();
    }

    if (rootJob != null) {
      rootJobId = rootJob.id;
    }
    if (parentJob != null) {
      parentJobId = parentJob.id;
    }
  }

  public void setProcessorServiceRegistration(ServiceRegistrationJpaImpl processorServiceRegistration) {
    this.processorServiceRegistration = processorServiceRegistration;
    if (processorServiceRegistration == null) {
      this.processingHost = null;
    } else {
      this.processingHost = processorServiceRegistration.getHost();
    }
  }

  public void setPayload(String payload) {
    this.payload = payload;
  }

  public String getPayload() {
    return payload;
  }

  public void setStatus(JobStatus status) {
    this.status = status.ordinal();
  }

  public void setDispatchable(boolean dispatchable) {
    this.dispatchable = dispatchable;
  }

  public void setVersion(long version) {
    this.version = version;
  }

  public long getVersion() {
    return version;
  }

  public void setOperation(String operation) {
    this.operation = operation;
  }

  public void setArguments(List<String> arguments) {
    this.arguments = arguments;
  }

  public List<String> getArguments() {
    return arguments;
  }

  public void setDateCreated(Instant dateCreated) {
    this.dateCreated = dateCreated;
  }

  public void setDateStarted(Instant dateStarted) {
    this.dateStarted = dateStarted;
  }

  public void setQueueTime(long queueTime) {
    this.queueTime = queueTime;
  }

  public void setDateCompleted(Instant dateCompleted) {
    this.dateCompleted = dateCompleted;
  }

  public void setRunTime(long runTime) {
    this.runTime = runTime;
  }

  public void setParentJob(JpaJob parentJob) {
    this.parentJob = parentJob;
    this.parentJobId = parentJob.id;
  }

  public void setRootJob(JpaJob rootJob) {
    this.rootJob = rootJob;
    this.rootJobId = rootJob.id;
  }

  public Long getId() {
    return id;
  }

  public ServiceRegistrationJpaImpl getProcessorServiceRegistration() {
    return processorServiceRegistration;
  }

  public ServiceRegistrationJpaImpl getCreatorServiceRegistration() {
    return creatorServiceRegistration;
  }

  public String getJobType() {
    return jobType;
  }

  public String getOperation() {
    return operation;
  }

  public Float getJobLoad() {
    return jobLoad;
  }

  public JobStatus getStatus() {
    return JobStatus.values()[status];
  }

  public boolean isDispatchable() {
    return dispatchable;
  }

  public JpaJob getRootJob() {
    return rootJob;
  }

  public JpaJob getParentJob() {
    return parentJob;
  }

  public Long getParentJobId() {
    return parentJobId;
  }

  public Long getRootJobId() {
    return rootJobId;
  }

  public String getCreatedHost() {
    return createdHost;
  }

  public String getProcessingHost() {
    return processingHost;
  }

  public List<JpaJob> getChildJobs() {
    return childJobs;
  }

  public Instant getDateCreated() {
    return dateCreated;
  }

  public Instant getDateStarted() {
    return dateStarted;
  }

  public Instant getDateCompleted() {
    return dateCompleted;
  }

  public String getCreator() {
    return creator;
  }

  @Override
  public String toString() {
    return String.format("Job {id:%d, operation:%s, status:%s}", id, operation, getStatus());
  }
}
