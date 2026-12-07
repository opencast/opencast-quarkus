package org.opencastproject.workflow.api;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Map;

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
