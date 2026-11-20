package org.opencast.quarkus.security.tenant;

import io.quarkiverse.multitenancy.http.runtime.config.HttpTenantConfig;
import io.quarkus.vertx.http.runtime.filters.Filters;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.util.List;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Resolves the tenant on the Vert.x router for every request, before Quarkus authenticates it, and
 * rejects requests whose tenant cannot be resolved (status from {@link RoutingContextTenantResolver}).
 *
 * <p>
 * The resolution itself lives in {@link RoutingContextTenantResolver}; the authentication
 * mechanism uses the same resolver and gets the cached result. This filter makes sure the tenant is
 * also enforced for requests that need no authentication.
 *
 * <p>
 * Code running before Quarkus REST reads the resolved tenant with {@code RequestTenant} (tenant-api).
 * The tenant id is not written to the extension's request-scoped {@code TenantContext}, because the
 * CDI request context is not active yet at this stage. The extension's JAX-RS filter fills
 * {@code TenantContext} once the request reaches Quarkus REST, from the same header and with the
 * same {@link OrganizationResolver}.
 */
@ApplicationScoped
public class PreAuthenticationTenantFilter {

    /**
     * Vert.x filter priority; higher runs first. Quarkus registers HTTP authentication at 200
     * and authorization at 100.
     */
    public static final int PRIORITY = 250;

    private static final Logger LOG = Logger.getLogger(PreAuthenticationTenantFilter.class);

    @Inject
    RoutingContextTenantResolver tenantResolver;

    @Inject
    HttpTenantConfig httpTenantConfig;

    @ConfigProperty(name = "opencast.tenant.pre-authentication.enabled", defaultValue = "true")
    boolean enabled;

    /**
     * Path prefixes that skip pre-authentication tenant resolution, for example the Quarkus
     * non-application endpoints (health, metrics). REST endpoints under these paths still go
     * through the extension's JAX-RS tenant filter.
     */
    @ConfigProperty(name = "opencast.tenant.pre-authentication.excluded-paths", defaultValue = "/q/")
    List<String> excludedPaths;

    /** Whether tenant resolution applies to this request path. */
    public boolean appliesTo(RoutingContext routingContext) {
        String path = routingContext.normalizedPath();
        return httpTenantConfig.enabled()
                && (path == null || excludedPaths.stream().noneMatch(p -> !p.isBlank() && path.startsWith(p)));
    }

    void register(@Observes Filters filters) {
        if (enabled) {
            filters.register(this::filter, PRIORITY);
        }
    }

    void filter(RoutingContext routingContext) {
        if (!appliesTo(routingContext)) {
            routingContext.next();
            return;
        }

        RoutingContextTenantResolver.Result result;
        try {
            result = tenantResolver.resolve(routingContext);
        } catch (RuntimeException e) {
            routingContext.fail(e);
            return;
        }

        if (result instanceof RoutingContextTenantResolver.Rejected rejected) {
            LOG.debugf("Rejecting request before authentication with status %d", rejected.status());
            routingContext.response().setStatusCode(rejected.status()).end();
            return;
        }
        routingContext.next();
    }
}
