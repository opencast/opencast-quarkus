package org.opencast.quarkus.security.tenant.api;

/**
 * Connection details of one tenant database, as listed in the tenant table of the central tenant
 * master database.
 */
public interface TenantDatabase {

    /** JDBC URL of the tenant database; starts with {@code jdbc:}. */
    String jdbcUrl();

    String username();

    /** The password, or {@code null} when the database needs none. */
    String password();

    /** Minimum number of pooled connections, at least 0. */
    int minPoolSize();

    /** Maximum number of pooled connections, at least 1 and not below {@link #minPoolSize()}. */
    int maxPoolSize();
}
