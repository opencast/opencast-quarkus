package org.opencast.quarkus.security.tenant;

import io.quarkiverse.multitenancy.core.runtime.api.TenantResolutionContext;
import io.vertx.core.MultiMap;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.ext.web.RoutingContext;
import java.util.Objects;
import java.util.Optional;

/**
 * {@link TenantResolutionContext} for the Vert.x HTTP layer.
 *
 * <p>
 * quarkus-multitenancy only ships {@code HttpTenantResolutionContext}, which wraps the JAX-RS
 * {@code ContainerRequestContext}. That object exists only once a request reaches Quarkus REST,
 * which is after Quarkus has authenticated it. This context wraps the Vert.x
 * {@link RoutingContext}, which is available to route filters that run before authentication
 * (see {@link PreAuthenticationTenantFilter}).
 *
 * <p>
 * Resolvers can ask for:
 * <ul>
 * <li>{@link RoutingContext}</li>
 * <li>{@link HttpServerRequest}</li>
 * <li>{@link MultiMap} (the request headers)</li>
 * </ul>
 * A request for {@code ContainerRequestContext} returns empty, so resolvers written only for the
 * JAX-RS context, including the extension's built-in ones, report {@code NotApplicable}.
 */
public final class RoutingTenantResolutionContext implements TenantResolutionContext {

    private final RoutingContext routingContext;

    public RoutingTenantResolutionContext(RoutingContext routingContext) {
        this.routingContext = Objects.requireNonNull(routingContext, "routingContext");
    }

    @Override
    public <T> Optional<T> get(Class<T> type) {
        if (type.isInstance(routingContext)) {
            return Optional.of(type.cast(routingContext));
        }
        HttpServerRequest request = routingContext.request();
        if (type.isInstance(request)) {
            return Optional.of(type.cast(request));
        }
        if (type.isInstance(request.headers())) {
            return Optional.of(type.cast(request.headers()));
        }
        return Optional.empty();
    }
}
