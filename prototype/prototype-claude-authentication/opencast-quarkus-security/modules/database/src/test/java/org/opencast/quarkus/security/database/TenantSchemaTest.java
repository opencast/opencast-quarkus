package org.opencast.quarkus.security.database;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Startup already proves the entity mapping matches tenant/01-schema.sql in
 * {@code opencast.db-scripts.directory} (schema-management.strategy=validate; see pom.xml). These tests read the tenantA test data through the
 * entities and check that every tenant's data script loads. The users table is mapped by the User
 * entity in core and tested in the distributions.
 */
@QuarkusTest
class TenantSchemaTest {

    @Inject
    EntityManager entityManager;

    /** Directory with the PostgreSQL scripts; set by surefire from the Maven property of the same name. */
    @ConfigProperty(name = "opencast.db-scripts.directory")
    String dbScriptsDirectory;

    @Test
    @Transactional
    void readsTenantDataThroughEntities() {
        List<String> names = entityManager
                .createQuery("select p.commonName from Plant p order by p.id", String.class).getResultList();
        assertEquals(List.of("Monstera", "Snake Plant", "Basil", "Aloe Vera", "Peace Lily"), names);

        Plant basil = entityManager.createQuery("from Plant where commonName = 'Basil'", Plant.class).getSingleResult();
        assertEquals(Sunlight.FULL_SUN, basil.sunlight);
        assertEquals("Ocimum basilicum", basil.scientificName);
    }

    @ParameterizedTest
    @ValueSource(strings = { "tenantA", "tenantB", "tenantC" })
    void dataScriptLoads(String tenant) throws SQLException {
        String url = "jdbc:h2:mem:check-" + tenant + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE";
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
                Statement statement = connection.createStatement()) {
            statement.execute("RUNSCRIPT FROM '" + dbScriptsDirectory + "/tenant/01-schema.sql'");
            statement.execute("RUNSCRIPT FROM '" + dbScriptsDirectory + "/" + tenant + "/02-data.sql'");
            assertEquals(2, count(statement, "users"));
            assertEquals(5, count(statement, "plant"));
        }
    }

    private static int count(Statement statement, String table) throws SQLException {
        try (ResultSet result = statement.executeQuery("SELECT count(*) FROM " + table)) {
            result.next();
            return result.getInt(1);
        }
    }
}
