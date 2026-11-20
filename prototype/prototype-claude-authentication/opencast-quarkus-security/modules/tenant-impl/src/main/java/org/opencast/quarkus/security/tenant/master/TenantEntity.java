package org.opencast.quarkus.security.tenant.master;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One row of the {@code tenant} table in the central tenant master database
 * (docker-testing-setup/db/tenant-master/01-schema.sql next to the project).
 *
 * <p>
 * Belongs to the persistence unit {@code tenant-master} (configured via
 * {@code quarkus.hibernate-orm."tenant-master".packages}), not to the multitenant default unit, so
 * it is always read from the master database, independent of the tenant of the current request.
 * Read-only by convention: tenants are managed directly in the database and {@link TenantRepository}
 * has no write methods. Do not add {@code @Immutable}: with the {@code StatelessSession} of the
 * generated repository, Hibernate 7.4 then fails while reading ("session is not an EventSource").
 */
@Entity
@Table(name = "tenant")
public class TenantEntity {

    /** Tenant id = value of the {@code Organization-Id} request header. */
    @Id
    @Column(name = "id", length = 64)
    public String id;

    @Column(name = "jdbc_url", nullable = false, length = 1024)
    public String jdbcUrl;

    @Column(name = "username", nullable = false, length = 128)
    public String username;

    /** Plain text for now; {@code null} if the database needs no password. */
    @Column(name = "password", length = 256)
    public String password;

    /** Disabled tenants are rejected with HTTP 401. */
    @Column(name = "enabled", nullable = false)
    public boolean enabled;

    @Column(name = "min_pool_size", nullable = false)
    public int minPoolSize;

    @Column(name = "max_pool_size", nullable = false)
    public int maxPoolSize;

    /** Never print the password, and not the URL either: it may embed credentials. */
    @Override
    public String toString() {
        return "TenantEntity[id=" + id + ", enabled=" + enabled + "]";
    }
}
