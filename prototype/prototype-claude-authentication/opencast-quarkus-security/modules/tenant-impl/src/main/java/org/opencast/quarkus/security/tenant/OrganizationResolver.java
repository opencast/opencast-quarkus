package org.opencast.quarkus.security.tenant;

import io.quarkiverse.multitenancy.core.runtime.api.TenantResolution;
import io.quarkiverse.multitenancy.core.runtime.api.TenantResolutionContext;
import io.quarkiverse.multitenancy.core.runtime.api.TenantResolver;
import io.quarkiverse.multitenancy.http.runtime.config.HttpTenantConfig;
import io.quarkiverse.multitenancy.http.runtime.validation.TenantIdValidator;
import io.vertx.core.http.HttpServerRequest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;
import org.opencast.quarkus.security.tenant.api.OrganizationIdHeader;
import org.opencast.quarkus.security.tenant.api.TenantConnectionCatalog;

/**
 * Resolves the tenant from the {@value OrganizationIdHeader#NAME} header
 * ({@code quarkus.multi-tenant.http.header-name}).
 *
 * <p>
 * Works with both resolution contexts:
 * <ul>
 * <li>the extension's JAX-RS context ({@code ContainerRequestContext}), used by its
 * {@code TenantFilter} for REST endpoints, and</li>
 * <li>{@link RoutingTenantResolutionContext} ({@code HttpServerRequest}), used by
 * {@link PreAuthenticationTenantFilter} before authentication.</li>
 * </ul>
 *
 * <p>
 * Outcomes:
 * <ul>
 * <li>header missing or blank: {@code Rejected} (HTTP 401), or {@code NotApplicable} when
 * {@code opencast.tenant.organization-id.required=false}, which falls back to the default
 * tenant;</li>
 * <li>value violating the tenant-id policy, or not an enabled tenant in the
 * {@link TenantConnectionCatalog} (the tenant table of the central tenant master database):
 * {@code Rejected} (HTTP 401). The policy is checked first so the catalog only ever sees
 * well-formed ids;</li>
 * <li>otherwise: {@code Resolved}.</li>
 * </ul>
 */
@ApplicationScoped
public class OrganizationResolver implements TenantResolver {

    private static final Logger LOG = Logger.getLogger(OrganizationResolver.class);

    @Inject
    HttpTenantConfig httpTenantConfig;

    @Inject
    TenantIdValidator tenantIdValidator;

    @Inject
    TenantConnectionCatalog catalog;

    @ConfigProperty(name = "opencast.tenant.organization-id.required", defaultValue = "true")
    boolean required;

    @Override
    public TenantResolution resolve(TenantResolutionContext context) {
        String headerName = httpTenantConfig.headerName();

        String value;
        var jaxRsRequest = context.get(ContainerRequestContext.class);
        var vertxRequest = context.get(HttpServerRequest.class);
        if (jaxRsRequest.isPresent()) {
            value = jaxRsRequest.get().getHeaderString(headerName);
        } else if (vertxRequest.isPresent()) {
            value = vertxRequest.get().getHeader(headerName);
        } else {
            return TenantResolution.notApplicable();
        }

        if (value == null || value.isBlank()) {
            if (!required) {
                return TenantResolution.notApplicable();
            }
            LOG.debugf("Rejecting request without '%s' header", headerName);
            return TenantResolution.rejected("Missing " + headerName + " header");
        }

        String tenantId = value.trim();
        // Do not log the raw value: it is untrusted until validated.
        if (tenantIdValidator.validate(tenantId).isPresent()) {
            LOG.debugf("Rejecting request with invalid organization in '%s' header", headerName);
            return TenantResolution.rejected("Invalid organization");
        }
        if (catalog.find(tenantId).isEmpty()) {
            LOG.debugf("Rejecting request with unknown organization in '%s' header", headerName);
            return TenantResolution.rejected("Unknown organization");
        }
        return TenantResolution.resolved(tenantId);
    }
}
