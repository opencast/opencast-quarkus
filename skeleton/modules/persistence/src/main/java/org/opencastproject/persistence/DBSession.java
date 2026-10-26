package org.opencastproject.persistence;

import jakarta.persistence.EntityManager;

import java.util.function.Function;

/**
 * The only way code in this project talks to the database (ADR-0005). Mirrors the shape of the old
 * {@code org.opencastproject.db.DBSession} so call sites port unchanged.
 *
 * <p>TEMPORARY: this is a minimal stand-in for the {@code db} package of {@code common} (P0-7). The checked variants
 * ({@code execChecked}, {@code execTxChecked}), the {@code Consumer} overloads (a lambda such as
 * {@code em -> em.persist(x)} would be ambiguous; return a value or {@code null}) and the {@code Queries} helpers
 * of the old package are not ported yet.
 * Swap for the {@code common} types once they exist, keeping {@link DBSessionFactory} as the tenant seam.
 */
public interface DBSession {

  /** Runs {@code fn} with an entity manager but without a transaction (reads). */
  <T> T exec(Function<EntityManager, T> fn);

  /**
   * Runs {@code fn} in a transaction. Nested calls on the same thread join the running transaction. Transaction
   * failures that can be retried (rollback, serialization failure, deadlock) are retried with exponential backoff.
   */
  <T> T execTx(Function<EntityManager, T> fn);
}
