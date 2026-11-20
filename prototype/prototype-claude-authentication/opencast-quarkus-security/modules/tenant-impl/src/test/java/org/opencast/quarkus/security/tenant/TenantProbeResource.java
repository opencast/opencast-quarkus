package org.opencast.quarkus.security.tenant;

import io.quarkiverse.multitenancy.core.runtime.context.TenantContext;
import io.quarkus.security.Authenticated;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import org.opencast.quarkus.security.tenant.testdata.TenantRecord;

@Path("/tenant-probe")
public class TenantProbeResource {

    @Inject
    TenantContext tenantContext;

    @Inject
    EntityManager entityManager;

    @Inject
    SecurityIdentity identity;

    @GET
    public String tenant() {
        return tenantContext.getTenantId().orElse("<none>");
    }

    /** Reads from the tenant database selected by the connection resolver. */
    @GET
    @Path("/record")
    @Transactional
    public String record() {
        return entityManager.find(TenantRecord.class, 1L).label;
    }

    /** Returns what the authentication mechanism saw: "routing-context-tenant|tenant-context-tenant". */
    @GET
    @Path("/authenticated")
    @Authenticated
    public String authenticated() {
        return identity.getAttribute(RecordingAuthenticationMechanism.TENANT_ON_ROUTING_CONTEXT) + "|"
                + identity.getAttribute(RecordingAuthenticationMechanism.TENANT_IN_TENANT_CONTEXT);
    }
}
