package org.opencastproject.spike.mtls;

import io.quarkus.security.credential.CertificateCredential;
import io.quarkus.security.identity.AuthenticationRequestContext;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.SecurityIdentityAugmentor;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Grants role {@link #ROLE} to every identity that was established by a client certificate. The TLS layer has already
 * checked the certificate against the trust store; the real implementation looks the CN / SAN up in the service
 * registry here (ADR-0006, decision 3) and can grant different roles per node.
 */
@ApplicationScoped
public class NodeRoleAugmentor implements SecurityIdentityAugmentor {

  public static final String ROLE = "node";

  @Override
  public Uni<SecurityIdentity> augment(SecurityIdentity identity, AuthenticationRequestContext context) {
    if (identity.isAnonymous() || identity.getCredential(CertificateCredential.class) == null) {
      return Uni.createFrom().item(identity);
    }
    return Uni.createFrom().item(QuarkusSecurityIdentity.builder(identity).addRole(ROLE).build());
  }
}
