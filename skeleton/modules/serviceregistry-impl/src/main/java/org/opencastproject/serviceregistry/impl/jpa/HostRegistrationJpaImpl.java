package org.opencastproject.serviceregistry.impl.jpa;

import jakarta.persistence.Access;
import jakarta.persistence.AccessType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.NamedQueries;
import jakarta.persistence.NamedQuery;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** A node (host) of the cluster. TEMPORARY: should implement {@code HostRegistration} from {@code common}. */
@Entity(name = "HostRegistration")
@Access(AccessType.FIELD)
@Table(
    name = "oc_host_registration",
    indexes = {
        @Index(name = "IX_oc_host_registration_online", columnList = ("online")),
        @Index(name = "IX_oc_host_registration_active", columnList = ("active")),
    },
    uniqueConstraints = @UniqueConstraint(columnNames = "host")
)
@NamedQueries({
    @NamedQuery(
        name = "HostRegistration.getMaxLoad",
        query = "SELECT sum(hr.maxLoad) FROM HostRegistration hr where hr.active = true"
    ),
    @NamedQuery(
        name = "HostRegistration.getMaxLoadByHostName",
        query = "SELECT hr.maxLoad FROM HostRegistration hr "
            + "where hr.baseUrl = :host and hr.active = true"
    ),
    @NamedQuery(
        name = "HostRegistration.byHostName",
        query = "SELECT hr from HostRegistration hr where hr.baseUrl = :host"
    ),
    @NamedQuery(
        name = "HostRegistration.jobStatistics",
        query = "select j.processorServiceRegistration.hostRegistration.id, j.status, count(j) "
            + "from Job j "
            + "where j.status in :status "
            + "group by j.processorServiceRegistration.hostRegistration.id, j.status"
    ),
    @NamedQuery(
        name = "HostRegistration.getAll",
        query = "SELECT hr FROM HostRegistration hr where hr.active = true"
    ),
})
public class HostRegistrationJpaImpl {

  @Id
  @Column(name = "id")
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "oc_host_registration_seq")
  @SequenceGenerator(name = "oc_host_registration_seq", sequenceName = "oc_host_registration_seq", allocationSize = 50)
  private Long id;

  @Column(name = "host", nullable = false)
  private String baseUrl;

  @Column(name = "address", nullable = false, length = 39)
  private String ipAddress;

  @Column(name = "node_name")
  private String nodeName;

  @Column(name = "memory", nullable = false)
  private long memory;

  @Column(name = "cores", nullable = false)
  private int cores;

  @Column(name = "max_load", nullable = false)
  private float maxLoad;

  @Column(name = "online", nullable = false)
  private boolean online = true;

  @Column(name = "active", nullable = false)
  private boolean active = true;

  @Column(name = "maintenance", nullable = false)
  private boolean maintenanceMode = false;

  public HostRegistrationJpaImpl() {
  }

  public HostRegistrationJpaImpl(
      String baseUrl,
      String address,
      String nodeName,
      long memory,
      int cores,
      float maxLoad,
      boolean online,
      boolean maintenance
  ) {
    this.baseUrl = baseUrl;
    this.ipAddress = address;
    this.nodeName = nodeName;
    this.memory = memory;
    this.cores = cores;
    this.maxLoad = maxLoad;
    this.online = online;
    this.maintenanceMode = maintenance;
    this.active = true;
  }

  public Long getId() {
    return id;
  }

  public void setId(Long id) {
    this.id = id;
  }

  public String getBaseUrl() {
    return baseUrl;
  }

  public void setBaseUrl(String baseUrl) {
    this.baseUrl = baseUrl;
  }

  public String getIpAddress() {
    return ipAddress;
  }

  public void setIpAddress(String address) {
    this.ipAddress = address;
  }

  public String getNodeName() {
    return nodeName;
  }

  public void setNodeName(String nodeName) {
    this.nodeName = nodeName;
  }

  public long getMemory() {
    return memory;
  }

  public void setMemory(long memory) {
    this.memory = memory;
  }

  public int getCores() {
    return cores;
  }

  public void setCores(int cores) {
    this.cores = cores;
  }

  public float getMaxLoad() {
    return maxLoad;
  }

  public void setMaxLoad(float maxLoad) {
    this.maxLoad = maxLoad;
  }

  public boolean isOnline() {
    return online;
  }

  public void setOnline(boolean online) {
    this.online = online;
  }

  public boolean isActive() {
    return active;
  }

  public void setActive(boolean active) {
    this.active = active;
  }

  public boolean isMaintenanceMode() {
    return maintenanceMode;
  }

  public void setMaintenanceMode(boolean maintenanceMode) {
    this.maintenanceMode = maintenanceMode;
  }

  @Override
  public int hashCode() {
    return toString().hashCode();
  }

  @Override
  public boolean equals(Object obj) {
    if (!(obj instanceof HostRegistrationJpaImpl other)) {
      return false;
    }
    return baseUrl.equals(other.getBaseUrl());
  }

  @Override
  public String toString() {
    return baseUrl;
  }
}
