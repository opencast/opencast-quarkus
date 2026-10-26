package org.opencastproject.persistence;

/**
 * The single seam for database access (ADR-0005). Call sites inject this and ask for a session; they never see an
 * {@code EntityManagerFactory}. A later tenant-aware implementation can pick the database (database per tenant)
 * here without touching any caller.
 */
public interface DBSessionFactory {

  /** A session for the current tenant (today: the one and only database). */
  DBSession createSession();
}
