package org.opencast.quarkus.security.tenant.api;

/**
 * The HTTP header that carries the tenant (organization) of a request.
 */
public interface OrganizationIdHeader {

    /**
     * Name of the HTTP header the tenant is resolved from.
     * Must match {@code quarkus.multi-tenant.http.header-name}.
     */
    String NAME = "Organization-Id";
}
