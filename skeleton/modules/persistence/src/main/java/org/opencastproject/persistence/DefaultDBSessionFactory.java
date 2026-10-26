package org.opencastproject.persistence;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManagerFactory;

import org.eclipse.microprofile.config.inject.ConfigProperty;

/** Single-database implementation: one persistence unit, one datasource, no tenant. */
@ApplicationScoped
public class DefaultDBSessionFactory implements DBSessionFactory {

  private final DBSessionImpl session;

  @Inject
  public DefaultDBSessionFactory(
      EntityManagerFactory emf,
      @ConfigProperty(name = "opencast.persistence.transaction-retries", defaultValue = "5") int maxRetries) {
    this.session = new DBSessionImpl(emf, maxRetries);
  }

  @Override
  public DBSession createSession() {
    return session;
  }
}
