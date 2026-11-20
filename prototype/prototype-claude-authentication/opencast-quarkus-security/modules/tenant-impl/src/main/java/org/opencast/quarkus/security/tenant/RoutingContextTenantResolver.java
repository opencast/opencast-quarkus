package org.opencast.quarkus.security.tenant;

import io.quarkiverse.multitenancy.core.runtime.api.TenantResolution;
import io.quarkiverse.multitenancy.core.runtime.api.TenantResolver;
import io.quarkiverse.multitenancy.core.runtime.core.TenantResolverRegistry;
import io.quarkiverse.multitenancy.http.runtime.config.HttpTenantConfig;
import io.quarkiverse.multitenancy.http.runtime.config.HttpTenantStrategy;
import io.quarkiverse.multitenancy.http.runtime.validation.TenantIdValidator;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.jboss.logging.Logger;
import org.opencast.quarkus.security.tenant.api.RequestTenant;

/**
 * Resolves the tenant of an HTTP request on the Vert.x layer, i.e. before Quarkus REST and before
 * the CDI request context exist. Used by {@link PreAuthenticationTenantFilter} and by the
 * authentication mechanism.
 *
 * <p>
 * Runs the custom {@link TenantResolver} chain with a {@link RoutingTenantResolutionContext} and
 * applies the extension's outcome rules: {@code Resolved} ids are checked against the tenant-id
 * policy, {@code Rejected} rejects the request, {@code NotApplicable} falls back to
 * {@code quarkus.multi-tenant.http.default-tenant}. Only custom resolvers run: the extension's
 * built-in strategies need the JAX-RS context.
 *
 * <p>
 * The outcome is cached on the {@link RoutingContext}, so resolving twice for the same request
 * costs nothing. A resolved tenant id is published where {@link RequestTenant} (tenant-api) reads it:
 * <ul>
 * <li>on the {@link RoutingContext}, and</li>
 * <li>in the request's Vert.x duplicated context, which follows the request onto worker threads.
 * Hibernate ORM reads it from there when the extension's request-scoped {@code TenantContext} is not
 * filled yet, e.g. while quarkus-security-jpa loads the user.</li>
 * </ul>
 */
@ApplicationScoped
public class RoutingContextTenantResolver {

    private static final String RESULT_ATTRIBUTE = RoutingContextTenantResolver.class.getName() + ".result";

    private static final Logger LOG = Logger.getLogger(RoutingContextTenantResolver.class);

    private static final Set<String> BUILT_IN_NAMES = Arrays.stream(HttpTenantStrategy.values())
            .map(Enum::name)
            .collect(Collectors.toUnmodifiableSet());

    /** Outcome of resolving the tenant of one request. */
    public sealed interface Result {
    }

    /** The request belongs to {@code tenantId} (already validated). */
    public record Resolved(String tenantId) implements Result {
    }

    /** The request must be rejected with {@code status}. */
    public record Rejected(int status, String reason) implements Result {
    }

    @Inject
    TenantResolverRegistry resolverRegistry;

    @Inject
    HttpTenantConfig httpTenantConfig;

    @Inject
    TenantIdValidator tenantIdValidator;

    /**
     * Resolves the tenant of the request, or returns the cached result if it was resolved before.
     * Must be called on the request's Vert.x context (event loop), not from a worker thread.
     *
     * @throws RuntimeException if a resolver fails (e.g. the catalog is broken)
     */
    public Result resolve(RoutingContext routingContext) {
        Result cached = routingContext.get(RESULT_ATTRIBUTE);
        if (cached != null) {
            return cached;
        }
        Result result = doResolve(routingContext);
        routingContext.put(RESULT_ATTRIBUTE, result);
        if (result instanceof Resolved resolved) {
            VertxRequestTenant.store(routingContext, resolved.tenantId());
        }
        return result;
    }

    private Result doResolve(RoutingContext routingContext) {
        TenantResolution outcome = runCustomResolvers(new RoutingTenantResolutionContext(routingContext));

        if (outcome instanceof TenantResolution.Rejected rejected) {
            LOG.debug("Tenant resolution on the routing context rejected the request");
            return new Rejected(401, rejected.reason());
        }

        String tenantId = outcome instanceof TenantResolution.Resolved resolved
                ? resolved.tenantId()
                : httpTenantConfig.defaultTenant();

        Optional<String> invalid = tenantIdValidator.validate(tenantId);
        if (invalid.isPresent()) {
            int status = httpTenantConfig.tenantId().rejectStatus();
            LOG.debugf("Rejecting tenant id on the routing context with status %d: %s", status, invalid.get());
            return new Rejected(status, "Invalid tenant id");
        }
        return new Resolved(tenantId);
    }

    private TenantResolution runCustomResolvers(RoutingTenantResolutionContext context) {
        for (TenantResolver resolver : resolverRegistry.orderedResolvers()) {
            if (!isCustom(resolver)) {
                continue;
            }
            TenantResolution result = resolver.resolve(context);
            if (!(result instanceof TenantResolution.NotApplicable)) {
                return result;
            }
        }
        return TenantResolution.notApplicable();
    }

    private static boolean isCustom(TenantResolver resolver) {
        String name = resolver.name();
        return name == null || name.isBlank() || !BUILT_IN_NAMES.contains(name);
    }
}
