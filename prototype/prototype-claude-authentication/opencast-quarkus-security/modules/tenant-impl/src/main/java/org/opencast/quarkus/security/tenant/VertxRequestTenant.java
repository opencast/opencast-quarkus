package org.opencast.quarkus.security.tenant;

import io.quarkus.security.identity.request.AuthenticationRequest;
import io.quarkus.vertx.http.runtime.security.HttpSecurityUtils;
import io.smallrye.common.vertx.ContextLocals;
import io.smallrye.common.vertx.VertxContext;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import org.opencast.quarkus.security.tenant.api.RequestTenant;

/**
 * {@link RequestTenant} backed by the places where {@link RoutingContextTenantResolver} stores the
 * resolved tenant: the {@link RoutingContext} and the request's Vert.x duplicated context. Each
 * request has its own duplicated context, so the value never leaks into another request; it also
 * follows the request onto worker threads.
 */
@ApplicationScoped
public class VertxRequestTenant implements RequestTenant {

    static final String ROUTING_CONTEXT_KEY = "opencast.tenant-id";
    static final String CONTEXT_LOCAL_KEY = "opencast.tenant-id";

    /** Stores the resolved tenant of the request. Must run on the request's Vert.x context. */
    static void store(RoutingContext routingContext, String tenantId) {
        routingContext.put(ROUTING_CONTEXT_KEY, tenantId);
        if (VertxContext.isOnDuplicatedContext()) {
            ContextLocals.put(CONTEXT_LOCAL_KEY, tenantId);
        }
    }

    @Override
    public Optional<String> of(RoutingContext routingContext) {
        return Optional.ofNullable(routingContext.get(ROUTING_CONTEXT_KEY));
    }

    @Override
    public Optional<String> of(AuthenticationRequest authenticationRequest) {
        RoutingContext routingContext = HttpSecurityUtils.getRoutingContextAttribute(authenticationRequest);
        return routingContext == null ? Optional.empty() : of(routingContext);
    }

    @Override
    public Optional<String> current() {
        return VertxContext.isOnDuplicatedContext() ? ContextLocals.get(CONTEXT_LOCAL_KEY) : Optional.empty();
    }
}
