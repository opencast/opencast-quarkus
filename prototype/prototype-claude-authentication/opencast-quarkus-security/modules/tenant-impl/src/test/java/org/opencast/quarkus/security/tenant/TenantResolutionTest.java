package org.opencast.quarkus.security.tenant;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.hibernate.orm.PersistenceUnitExtension;
import io.quarkus.hibernate.orm.runtime.tenant.TenantConnectionResolver;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.opencast.quarkus.security.tenant.api.OrganizationIdHeader;
import org.opencast.quarkus.security.tenant.api.TenantConnectionCatalog;

@QuarkusTest
@TestProfile(H2TenantDatabasesProfile.class)
class TenantResolutionTest {

    @Inject
    @PersistenceUnitExtension
    TenantConnectionResolver connectionResolver;

    @Inject
    TenantConnectionCatalog catalog;

    @Inject
    @DataSource(DatabaseTenantConnectionCatalog.MASTER_DATASOURCE)
    AgroalDataSource tenantMaster;

    // --- tenant resolution from the Organization-Id header -----------------------------

    @Test
    void resolvesTenantFromOrganizationIdHeader() {
        given().header(OrganizationIdHeader.NAME, "tenant1")
                .when().get("/tenant-probe")
                .then().statusCode(200).body(is("tenant1"));
    }

    @Test
    void trimsHeaderValue() {
        given().header(OrganizationIdHeader.NAME, "  tenant2  ")
                .when().get("/tenant-probe")
                .then().statusCode(200).body(is("tenant2"));
    }

    @Test
    void rejectsRequestWithoutHeader() {
        given().when().get("/tenant-probe")
                .then().statusCode(401);
    }

    @Test
    void rejectsBlankHeader() {
        given().header(OrganizationIdHeader.NAME, "   ")
                .when().get("/tenant-probe")
                .then().statusCode(401);
    }

    @Test
    void rejectsUnknownOrganization() {
        given().header(OrganizationIdHeader.NAME, "tenant9")
                .when().get("/tenant-probe")
                .then().statusCode(401);
    }

    @Test
    void rejectsInvalidOrganizationId() {
        given().header(OrganizationIdHeader.NAME, "org;DROP TABLE")
                .when().get("/tenant-probe")
                .then().statusCode(401);
    }

    @Test
    void rejectsReservedBootstrapTenant() {
        given().header(OrganizationIdHeader.NAME, "__bootstrap")
                .when().get("/tenant-probe/record")
                .then().statusCode(401);
    }

    @Test
    void ignoresDefaultXTenantHeader() {
        // X-Tenant would be picked up by the ORM header fallback if it were still enabled.
        given().header("X-Tenant", "tenant1")
                .when().get("/tenant-probe/record")
                .then().statusCode(401);
    }

    @Test
    void ignoresTenantCookie() {
        given().cookie("tenant_cookie", "tenant1")
                .when().get("/tenant-probe")
                .then().statusCode(401);
    }

    // --- database routing ---------------------------------------------------------------

    @Test
    void routesTenant1ToItsDatabase() {
        given().header(OrganizationIdHeader.NAME, "tenant1")
                .when().get("/tenant-probe/record")
                .then().statusCode(200).body(is("tenant1"));
    }

    @Test
    void routesTenant2ToItsDatabase() {
        given().header(OrganizationIdHeader.NAME, "tenant2")
                .when().get("/tenant-probe/record")
                .then().statusCode(200).body(is("tenant2"));
    }

    @Test
    void usesProgrammaticTenantConnectionResolver() {
        org.junit.jupiter.api.Assertions.assertTrue(
                connectionResolver instanceof ProgrammaticTenantConnectionResolver,
                () -> "Unexpected resolver: " + connectionResolver.getClass());
    }

    @Test
    void connectionResolverRejectsTenantsWithoutDataSource() {
        assertThrows(UnknownTenantException.class, () -> connectionResolver.resolve("tenant9"));
        assertThrows(UnknownTenantException.class, () -> connectionResolver.resolve("<default>"));
    }

    @Test
    void connectionResolverServesBootstrapTenantForHibernateStartup() {
        org.junit.jupiter.api.Assertions.assertNotNull(connectionResolver.resolve("__bootstrap"));
    }

    // --- resolution before authentication ---------------------------------------------

    @Test
    void tenantIsResolvedBeforeAuthentication() {
        // The tenant is on the RoutingContext during authentication. TenantContext cannot hold it
        // yet because the CDI request context only becomes active in Quarkus REST.
        given().header(OrganizationIdHeader.NAME, "tenant2")
                .header(RecordingAuthenticationMechanism.USER_HEADER, "alice")
                .when().get("/tenant-probe/authenticated")
                .then().statusCode(200).body(is("tenant2|<request context inactive>"));
    }

    @Test
    void rejectedTenantNeverReachesAuthentication() {
        int before = RecordingAuthenticationMechanism.INVOCATIONS.get();
        given().header(OrganizationIdHeader.NAME, "tenant9")
                .header(RecordingAuthenticationMechanism.USER_HEADER, "alice")
                .when().get("/tenant-probe/authenticated")
                .then().statusCode(401);
        org.junit.jupiter.api.Assertions.assertEquals(before, RecordingAuthenticationMechanism.INVOCATIONS.get());
    }

    @Test
    void excludedPathsSkipPreAuthenticationResolution() {
        // Without the exclusion this would be 401 (missing Organization-Id), not 404.
        given().when().get("/q/does-not-exist")
                .then().statusCode(404);
    }

    // --- tenants from the central tenant master database --------------------------------

    @Test
    void catalogContainsEnabledTenantsFromMasterDatabase() {
        org.junit.jupiter.api.Assertions.assertEquals(java.util.Set.of("tenant1", "tenant2"), catalog.tenantIds());
    }

    @Test
    void tenantAddedAndDisabledAtRuntimeWithoutRestart() throws SQLException {
        given().header(OrganizationIdHeader.NAME, "tenant3")
                .when().get("/tenant-probe/record")
                .then().statusCode(401);
        try {
            executeOnMaster("INSERT INTO tenant (id, jdbc_url, username) VALUES ('tenant3', "
                    + "'jdbc:h2:mem:tenant3;DB_CLOSE_DELAY=-1;INIT=RUNSCRIPT FROM ''classpath:h2/tenant3.sql''', 'sa')");
            catalog.refresh();
            given().header(OrganizationIdHeader.NAME, "tenant3")
                    .when().get("/tenant-probe/record")
                    .then().statusCode(200).body(is("tenant3"));

            executeOnMaster("UPDATE tenant SET enabled = FALSE WHERE id = 'tenant3'");
            catalog.refresh();
            given().header(OrganizationIdHeader.NAME, "tenant3")
                    .when().get("/tenant-probe/record")
                    .then().statusCode(401);
        } finally {
            executeOnMaster("DELETE FROM tenant WHERE id = 'tenant3'");
            catalog.refresh();
        }
    }

    @Test
    void ignoresTenantRowsWithInvalidOrReservedIds() throws SQLException {
        try {
            executeOnMaster("INSERT INTO tenant (id, jdbc_url, username) VALUES "
                    + "('__bootstrap', 'jdbc:h2:mem:x', 'sa'), ('bad id', 'jdbc:h2:mem:x', 'sa'), "
                    + "('no-jdbc', 'not-a-url', 'sa')");
            catalog.refresh();
            org.junit.jupiter.api.Assertions.assertEquals(java.util.Set.of("tenant1", "tenant2"), catalog.tenantIds());
        } finally {
            executeOnMaster("DELETE FROM tenant WHERE id IN ('__bootstrap', 'bad id', 'no-jdbc')");
            catalog.refresh();
        }
    }

    private void executeOnMaster(String sql) throws SQLException {
        try (Connection connection = tenantMaster.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
