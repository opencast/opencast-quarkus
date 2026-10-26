package org.opencastproject.serviceregistry.impl;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Map;

/** Runs the tests against MariaDB started by Dev Services (Testcontainers; needs Docker). */
public class MariaDbProfile implements QuarkusTestProfile {
  @Override
  public Map<String, String> getConfigOverrides() {
    return Map.of(
        "quarkus.datasource.db-kind", "mariadb",
        "quarkus.flyway.placeholders.ts", "TIMESTAMP(6)",
        "quarkus.flyway.placeholders.text_medium", "MEDIUMTEXT",
        "quarkus.flyway.placeholders.text_long", "LONGTEXT");
  }
}
