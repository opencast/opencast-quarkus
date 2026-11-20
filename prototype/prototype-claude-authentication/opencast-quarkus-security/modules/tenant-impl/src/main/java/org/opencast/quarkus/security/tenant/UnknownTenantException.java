package org.opencast.quarkus.security.tenant;

/**
 * Thrown when a tenant id has no database connection configured.
 */
public class UnknownTenantException extends RuntimeException {

    public UnknownTenantException(String tenantId) {
        // The id has already passed the tenant-id pattern check, so it is safe to log.
        super("No database configured for tenant '" + tenantId + "'");
    }
}
