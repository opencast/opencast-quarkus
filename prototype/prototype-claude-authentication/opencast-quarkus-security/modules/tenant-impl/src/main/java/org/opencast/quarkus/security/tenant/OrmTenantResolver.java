package org.opencast.quarkus.security.tenant;

import io.quarkiverse.multitenancy.core.runtime.context.ReservedTenantIds;
import io.quarkiverse.multitenancy.core.runtime.context.TenantContext;
import io.quarkus.arc.Arc;
import io.quarkus.hibernate.orm.PersistenceUnitExtension;
import io.quarkus.hibernate.orm.runtime.tenant.TenantResolver;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Optional;
import org.opencast.quarkus.security.tenant.api.RequestTenant;

/**
 * Tells Hibernate ORM which tenant database to use. Replaces the quarkus-multitenancy
 * {@code OrmTenantResolverAdapter} (a default bean) for the default persistence unit.
 *
 * <p>
 * Like the adapter, it uses the extension's request-scoped {@link TenantContext}, filled by the
 * extension's JAX-RS filter once a request reaches Quarkus REST. In addition, it falls back to
 * {@link RequestTenant#current()}: the tenant that {@link RoutingContextTenantResolver} resolved on the
 * Vert.x layer. That fallback is what makes ORM work during authentication: quarkus-security-jpa
 * loads the user on a worker thread inside a <em>fresh</em> CDI request context, where
 * {@code TenantContext} is empty, but the worker still runs on the request's Vert.x duplicated
 * context.
 *
 * <p>
 * Outside any request (Hibernate startup), the reserved {@code __bootstrap} tenant is used, which
 * {@link ProgrammaticTenantConnectionResolver} maps to the tenant master database. Inside a request
 * without a tenant, ORM access fails instead of silently picking another tenant.
 */
@ApplicationScoped
@PersistenceUnitExtension
public class OrmTenantResolver implements TenantResolver {

    @Inject
    TenantContext tenantContext;

    @Inject
    RequestTenant requestTenant;

    @Override
    public String getDefaultTenantId() {
        return ReservedTenantIds.ORM_BOOTSTRAP;
    }

    @Override
    public String resolveTenantId() {
        Optional<String> fromTenantContext = Arc.container().requestContext().isActive()
                ? tenantContext.getTenantId()
                : Optional.empty();
        Optional<String> fromRequest = requestTenant.current();

        if (fromTenantContext.isEmpty() && fromRequest.isEmpty()) {
            if (!Arc.container().requestContext().isActive()) {
                return ReservedTenantIds.ORM_BOOTSTRAP;
            }
            throw new IllegalStateException("Tenant not set before ORM access");
        }
        if (fromTenantContext.isPresent() && fromRequest.isPresent()
                && !fromTenantContext.get().equals(fromRequest.get())) {
            // Both are resolved from the same header with the same resolver; a mismatch is a bug.
            throw new IllegalStateException("Conflicting tenants for the current request");
        }

        String tenantId = fromTenantContext.orElseGet(fromRequest::get);
        if (ReservedTenantIds.isReserved(tenantId)) {
            throw new IllegalStateException("Reserved tenant id cannot be used for ORM access");
        }
        return tenantId;
    }
}
