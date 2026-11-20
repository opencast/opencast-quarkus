package org.opencast.quarkus.security.tenant.api;

import java.util.Optional;
import java.util.Set;

/**
 * The tenants that exist and how to reach their databases.
 *
 * <p>
 * The implementation in tenant-impl reads the tenant table of the central tenant master database
 * and keeps the result in memory. {@link #find(String)} and {@link #tenantIds()} only read that
 * in-memory copy and never block, so they may be called on the Vert.x event loop.
 */
public interface TenantConnectionCatalog {

    /**
     * @param tenantId an already validated tenant id
     * @return the tenant's database, or empty if the tenant does not exist or is disabled
     */
    Optional<TenantDatabase> find(String tenantId);

    /** Ids of all enabled tenants. */
    Set<String> tenantIds();

    /**
     * Reloads the tenants now, e.g. right after a tenant was created, instead of waiting for the
     * periodic reload. Blocks: do not call it on the event loop.
     *
     * @throws IllegalStateException if the tenant master database cannot be read
     */
    void refresh();
}
