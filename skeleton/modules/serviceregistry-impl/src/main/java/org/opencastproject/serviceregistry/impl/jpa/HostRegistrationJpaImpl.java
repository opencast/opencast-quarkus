package org.opencastproject.serviceregistry.impl.jpa;

import org.opencastproject.serviceregistry.api.HostRegistration;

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

/** A node (host) of the cluster. */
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
public class HostRegistrationJpaImpl implements HostRegistration {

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

  @Override
  public Long getId() {
    return id;
  }

  public void setId(Long id) {
    this.id = id;
  }

  @Override
  public String getBaseUrl() {
    return baseUrl;
  }

  @Override
  public void setBaseUrl(String baseUrl) {
    this.baseUrl = baseUrl;
  }

  @Override
  public String getIpAddress() {
    return ipAddress;
  }

  @Override
  public void setIpAddress(String address) {
    this.ipAddress = address;
  }

  @Override
  public String getNodeName() {
    return nodeName;
  }

  @Override
  public void setNodeName(String nodeName) {
    this.nodeName = nodeName;
  }

  @Override
  public long getMemory() {
    return memory;
  }

  @Override
  public void setMemory(long memory) {
    this.memory = memory;
  }

  @Override
  public int getCores() {
    return cores;
  }

  @Override
  public void setCores(int cores) {
    this.cores = cores;
  }

  @Override
  public float getMaxLoad() {
    return maxLoad;
  }

  @Override
  public void setMaxLoad(float maxLoad) {
    this.maxLoad = maxLoad;
  }

  @Override
  public boolean isOnline() {
    return online;
  }

  @Override
  public void setOnline(boolean online) {
    this.online = online;
  }

  @Override
  public boolean isActive() {
    return active;
  }

  @Override
  public void setActive(boolean active) {
    this.active = active;
  }

  @Override
  public boolean isMaintenanceMode() {
    return maintenanceMode;
  }

  @Override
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
