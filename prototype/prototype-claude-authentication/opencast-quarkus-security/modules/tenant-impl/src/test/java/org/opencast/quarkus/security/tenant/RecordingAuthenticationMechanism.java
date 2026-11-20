package org.opencast.quarkus.security.tenant;

import io.quarkiverse.multitenancy.core.runtime.context.TenantContext;
import io.quarkus.arc.Arc;
import io.quarkus.security.identity.IdentityProviderManager;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.request.AuthenticationRequest;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.vertx.http.runtime.security.ChallengeData;
import io.quarkus.vertx.http.runtime.security.HttpAuthenticationMechanism;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.opencast.quarkus.security.tenant.api.RequestTenant;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Test authentication mechanism that records which tenant was available while Quarkus
 * authenticated the request. Authenticates any request carrying {@value #USER_HEADER}.
 */
@ApplicationScoped
public class RecordingAuthenticationMechanism implements HttpAuthenticationMechanism {

    static final String USER_HEADER = "X-Test-User";
    static final String TENANT_ON_ROUTING_CONTEXT = "tenant-on-routing-context";
    static final String TENANT_IN_TENANT_CONTEXT = "tenant-in-tenant-context";

    static final AtomicInteger INVOCATIONS = new AtomicInteger();

    @Inject
    TenantContext tenantContext;

    @Inject
    RequestTenant requestTenant;

    @Override
    public Uni<SecurityIdentity> authenticate(RoutingContext context, IdentityProviderManager identityProviderManager) {
        INVOCATIONS.incrementAndGet();
        String user = context.request().getHeader(USER_HEADER);
        if (user == null) {
            return Uni.createFrom().nullItem();
        }
        String onRoutingContext = requestTenant.of(context).orElse("<none>");
        String inTenantContext = Arc.container().requestContext().isActive()
                ? tenantContext.getTenantId().orElse("<none>")
                : "<request context inactive>";
        return Uni.createFrom().item(QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(user))
                .addAttribute(TENANT_ON_ROUTING_CONTEXT, onRoutingContext)
                .addAttribute(TENANT_IN_TENANT_CONTEXT, inTenantContext)
                .build());
    }

    @Override
    public Uni<ChallengeData> getChallenge(RoutingContext context) {
        return Uni.createFrom().item(new ChallengeData(401, null, null));
    }

    @Override
    public Set<Class<? extends AuthenticationRequest>> getCredentialTypes() {
        return Set.of();
    }
}
