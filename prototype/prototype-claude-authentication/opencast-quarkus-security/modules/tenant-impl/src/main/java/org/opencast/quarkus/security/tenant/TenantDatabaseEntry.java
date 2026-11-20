package org.opencast.quarkus.security.tenant;

import java.util.Objects;
import org.opencast.quarkus.security.tenant.api.TenantDatabase;

/**
 * {@link TenantDatabase} read from one row of the {@code tenant} table. Rejects invalid connection
 * data on creation.
 */
public record TenantDatabaseEntry(String jdbcUrl, String username, String password, int minPoolSize, int maxPoolSize)
        implements TenantDatabase {

    public TenantDatabaseEntry {
        Objects.requireNonNull(jdbcUrl, "jdbcUrl");
        Objects.requireNonNull(username, "username");
        if (!jdbcUrl.startsWith("jdbc:")) {
            throw new IllegalArgumentException("jdbcUrl must start with 'jdbc:'");
        }
        if (username.isBlank()) {
            throw new IllegalArgumentException("username must not be blank");
        }
        if (minPoolSize < 0 || maxPoolSize < 1 || minPoolSize > maxPoolSize) {
            throw new IllegalArgumentException("Pool sizes must satisfy 0 <= minPoolSize <= maxPoolSize and maxPoolSize >= 1");
        }
    }

    /** Never print the password, and not the URL either: it may embed credentials. */
    @Override
    public String toString() {
        return "TenantDatabaseEntry[username=" + username + ", password=<redacted>, minPoolSize=" + minPoolSize
                + ", maxPoolSize=" + maxPoolSize + "]";
    }
}
