package org.opencast.quarkus.security.tenant;

import io.quarkus.test.junit.QuarkusTestProfile;
import java.util.Map;

/**
 * Replaces the PostgreSQL tenant master database from application.properties with an in-memory
 * H2 database (src/test/resources/h2/tenant-master.sql). Its tenant table points tenant1 and
 * tenant2 at further in-memory H2 databases, each holding one tenant_record row labelled with the
 * tenant name, so the tests can tell which database a request was routed to.
 */
public class H2TenantDatabasesProfile implements QuarkusTestProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        String master = "quarkus.datasource." + DatabaseTenantConnectionCatalog.MASTER_DATASOURCE + ".";
        return Map.of(
                master + "db-kind", "h2",
                master + "username", "sa",
                master + "password", "",
                master + "jdbc.url", "jdbc:h2:mem:tenant-master;DB_CLOSE_DELAY=-1;"
                        + "INIT=RUNSCRIPT FROM 'classpath:h2/tenant-master.sql'",
                // Tests trigger reloads explicitly with TenantConnectionCatalog.refresh().
                "opencast.tenant.catalog.refresh-interval", "1h");
    }
}
