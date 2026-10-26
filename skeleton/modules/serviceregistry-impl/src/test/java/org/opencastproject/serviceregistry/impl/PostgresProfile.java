package org.opencastproject.serviceregistry.impl;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Map;

/** Runs the tests against PostgreSQL started by Dev Services (Testcontainers; needs Docker). */
public class PostgresProfile implements QuarkusTestProfile {
  @Override
  public Map<String, String> getConfigOverrides() {
    return Map.of(
        "quarkus.datasource.db-kind", "postgresql",
        "quarkus.flyway.placeholders.text_medium", "TEXT",
        "quarkus.flyway.placeholders.text_long", "TEXT");
  }
}
