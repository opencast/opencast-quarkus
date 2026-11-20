package org.opencast.quarkus.security.authentication;

import io.quarkus.security.identity.IdentityProviderManager;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.request.AuthenticationRequest;
import io.quarkus.vertx.http.runtime.security.BasicAuthenticationMechanism;
import io.quarkus.vertx.http.runtime.security.ChallengeData;
import io.quarkus.vertx.http.runtime.security.HttpAuthenticationMechanism;
import io.quarkus.vertx.http.runtime.security.HttpCredentialTransport;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Set;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Opencast's HTTP authentication mechanism, the single place where the supported authentication
 * methods are combined. For now it only delegates to Quarkus' {@link BasicAuthenticationMechanism},
 * which reads the {@code Authorization: Basic} header and lets the identity providers (e.g.
 * quarkus-security-jpa) check the credentials.
 *
 * <p>
 * Tenant resolution is not done here: the tenant module's {@code PreAuthenticationTenantFilter}
 * runs before Quarkus authentication and rejects requests without a valid tenant, and Hibernate ORM
 * reads the resolved tenant from the request (see the tenant module's {@code OrmTenantResolver}).
 *
 * <p>
 * Quarkus' own basic mechanism is disabled ({@code quarkus.http.auth.basic=false}) so that basic
 * authentication runs only through this mechanism.
 */
@ApplicationScoped
public class OpencastAuthenticationMechanism implements HttpAuthenticationMechanism {

    private final BasicAuthenticationMechanism basic;

    @Inject
    public OpencastAuthenticationMechanism(
            @ConfigProperty(name = "opencast.authentication.basic.realm", defaultValue = "Opencast") String realm) {
        this.basic = new BasicAuthenticationMechanism(realm, false);
    }

    @Override
    public Uni<SecurityIdentity> authenticate(RoutingContext context, IdentityProviderManager identityProviderManager) {
        return basic.authenticate(context, identityProviderManager);
    }

    @Override
    public Uni<ChallengeData> getChallenge(RoutingContext context) {
        return basic.getChallenge(context);
    }

    @Override
    public Set<Class<? extends AuthenticationRequest>> getCredentialTypes() {
        return basic.getCredentialTypes();
    }

    @Override
    public Uni<HttpCredentialTransport> getCredentialTransport(RoutingContext context) {
        return basic.getCredentialTransport(context);
    }

    @Override
    public int getPriority() {
        return basic.getPriority();
    }
}
