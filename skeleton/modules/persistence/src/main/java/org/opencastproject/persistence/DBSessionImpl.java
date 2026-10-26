package org.opencastproject.persistence;

import io.quarkus.narayana.jta.QuarkusTransaction;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.transaction.RollbackException;

import java.sql.SQLException;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;

/** Thread-safe: the entity manager of a running transaction is kept per thread so that nested calls join it. */
class DBSessionImpl implements DBSession {

  /** SQL state class 40 (transaction rollback), see the old {@code SqlState}. */
  private static final Set<String> RETRYABLE_SQL_STATES = Set.of("40000", "40001", "40002", "40003", "40P01");
  private static final Random RAND = new Random();

  private final EntityManagerFactory emf;
  private final int maxTransactionRetries;
  private final ThreadLocal<EntityManager> current = new ThreadLocal<>();

  DBSessionImpl(EntityManagerFactory emf, int maxTransactionRetries) {
    this.emf = emf;
    this.maxTransactionRetries = maxTransactionRetries;
  }

  @Override
  public <T> T exec(Function<EntityManager, T> fn) {
    var em = current.get();
    if (em != null) {
      return fn.apply(em);
    }
    em = emf.createEntityManager();
    try {
      return fn.apply(em);
    } finally {
      em.close();
    }
  }

  @Override
  public <T> T execTx(Function<EntityManager, T> fn) {
    if (current.get() != null) {
      // Already in a transaction: opening another one can lead to deadlocks.
      return fn.apply(current.get());
    }
    RuntimeException last = null;
    for (int attempt = 0; attempt < maxTransactionRetries; attempt++) {
      try {
        return QuarkusTransaction.requiringNew().call(() -> {
          var em = emf.createEntityManager();
          current.set(em);
          try {
            return fn.apply(em);
          } finally {
            current.remove();
            em.close();
          }
        });
      } catch (RuntimeException e) {
        if (!isTransactionException(e)) {
          throw e;
        }
        last = e;
      }
      try {
        Thread.sleep((long) (Math.pow(2, attempt) * 100) + RAND.nextInt(100));
      } catch (InterruptedException ie) {
        Thread.currentThread().interrupt();
        throw last;
      }
    }
    throw last;
  }

  /** Whether the failure has something to do with the transaction itself and is worth retrying. */
  static boolean isTransactionException(Throwable t) {
    for (var c = t; c != null; c = c.getCause() == c ? null : c.getCause()) {
      if (c instanceof RollbackException) {
        return true;
      }
      if (c instanceof SQLException sql && sql.getSQLState() != null
          && RETRYABLE_SQL_STATES.contains(sql.getSQLState())) {
        return true;
      }
    }
    return false;
  }
}
