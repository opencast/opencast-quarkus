package org.opencastproject.serviceregistry.impl.jpa;

import jakarta.persistence.Access;
import jakarta.persistence.AccessType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.NamedQueries;
import jakarta.persistence.NamedQuery;
import jakarta.persistence.Table;

import java.time.Instant;

/** Single-row lease table used to elect the node that dispatches jobs. The row is seeded by the Flyway migration. */
@Entity(name = "DispatchLock")
@Access(AccessType.FIELD)
@Table(name = "oc_dispatch_lock")
@NamedQueries({
    @NamedQuery(
        name = "DispatchLock.acquire",
        query = "UPDATE DispatchLock d SET d.owner = :owner, d.leaseExpires = :leaseExpires "
            + "WHERE d.id = :id AND (d.owner = :owner OR d.leaseExpires < instant)"
    ),
    @NamedQuery(
        name = "DispatchLock.release",
        query = "UPDATE DispatchLock d SET d.owner = null, d.leaseExpires = instant "
            + "WHERE d.id = :id AND d.owner = :owner"
    ),
})
public class DispatchLockJpaImpl {

  public static final long SINGLETON_ID = 1L;

  @Id
  @Column(name = "id")
  private Long id;

  @Column(name = "owner")
  private String owner;

  @Column(name = "lease_expires", nullable = false)
  private Instant leaseExpires = Instant.EPOCH;

  public DispatchLockJpaImpl() {
  }

  public DispatchLockJpaImpl(long id) {
    this.id = id;
  }

  public Long getId() {
    return id;
  }

  public String getOwner() {
    return owner;
  }

  public void setOwner(String owner) {
    this.owner = owner;
  }

  public Instant getLeaseExpires() {
    return leaseExpires;
  }

  public void setLeaseExpires(Instant leaseExpires) {
    this.leaseExpires = leaseExpires;
  }
}
