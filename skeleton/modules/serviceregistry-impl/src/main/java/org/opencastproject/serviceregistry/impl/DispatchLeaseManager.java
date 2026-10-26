package org.opencastproject.serviceregistry.impl;

import org.opencastproject.persistence.DBSession;
import org.opencastproject.serviceregistry.impl.jpa.DispatchLockJpaImpl;

import java.time.Instant;

/**
 * Elects the node that dispatches jobs: a lease on the single {@code oc_dispatch_lock} row. Ported from the old class
 * of the same name; the row is seeded by the Flyway migration instead of lazily at runtime.
 */
public class DispatchLeaseManager {

  private final DBSession db;
  private final String owner;
  private final long leaseTimeoutSeconds;

  public DispatchLeaseManager(DBSession db, String owner, long leaseTimeoutSeconds) {
    this.db = db;
    this.owner = owner;
    this.leaseTimeoutSeconds = leaseTimeoutSeconds;
  }

  /** Acquire the lease or renew it if this node already holds it. @return whether this node is the dispatcher */
  public boolean tryAcquireOrRenew() {
    var newExpiry = Instant.now().plusSeconds(leaseTimeoutSeconds);
    int updated = db.execTx(em -> em.createNamedQuery("DispatchLock.acquire")
        .setParameter("id", DispatchLockJpaImpl.SINGLETON_ID)
        .setParameter("owner", owner)
        .setParameter("leaseExpires", newExpiry)
        .executeUpdate());
    return updated == 1;
  }

  /** Release the lease if held, so another node can take over before it expires. */
  public void release() {
    db.execTx(em -> em.createNamedQuery("DispatchLock.release")
        .setParameter("id", DispatchLockJpaImpl.SINGLETON_ID)
        .setParameter("owner", owner)
        .executeUpdate());
  }
}
