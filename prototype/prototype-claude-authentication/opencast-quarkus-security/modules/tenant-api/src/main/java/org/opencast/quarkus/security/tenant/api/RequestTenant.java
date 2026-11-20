package org.opencast.quarkus.security.tenant.api;

import io.quarkus.security.identity.request.AuthenticationRequest;
import io.vertx.ext.web.RoutingContext;
import java.util.Optional;

/**
 * The tenant of the current HTTP request, available before the request reaches Quarkus REST.
 * Inject it as a CDI bean.
 *
 * <p>
 * The tenant is resolved on the Vert.x layer, before authentication. The extension's
 * request-scoped {@code TenantContext} is only filled later, in Quarkus REST, because the CDI
 * request context is not active during authentication. Use this in authentication mechanisms,
 * identity providers and other code that runs before Quarkus REST; in REST endpoints and services,
 * {@code TenantContext} works as well.
 */
public interface RequestTenant {

    /** For {@code HttpAuthenticationMechanism}s: the tenant resolved for this request, if any. */
    Optional<String> of(RoutingContext routingContext);

    /** For {@code IdentityProvider}s: the tenant of the HTTP request behind the authentication request. */
    Optional<String> of(AuthenticationRequest authenticationRequest);

    /**
     * The tenant of the request being processed on the current thread. Works on worker threads that
     * continue the request, e.g. during blocking authentication. Empty outside a request or before
     * the tenant was resolved.
     */
    Optional<String> current();
}
