package org.opencastproject.node.security;

import io.quarkus.security.credential.CertificateCredential;
import io.quarkus.security.identity.AuthenticationRequestContext;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.SecurityIdentityAugmentor;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import javax.naming.InvalidNameException;
import javax.naming.ldap.LdapName;
import javax.naming.ldap.Rdn;
import java.security.cert.CertificateParsingException;
import java.security.cert.X509Certificate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Grants role {@link #ROLE} to every identity that was established by a client certificate and is accepted by the
 * {@link NodeDirectory}. The TLS layer has already checked the certificate against the trust store (ADR-0006).
 */
@ApplicationScoped
public class NodeRoleAugmentor implements SecurityIdentityAugmentor {

  public static final String ROLE = "node";

  private static final int SAN_DNS_NAME = 2;

  @Inject
  NodeDirectory nodes;

  @Override
  public Uni<SecurityIdentity> augment(SecurityIdentity identity, AuthenticationRequestContext context) {
    if (identity.isAnonymous()) {
      return Uni.createFrom().item(identity);
    }
    CertificateCredential credential = identity.getCredential(CertificateCredential.class);
    if (credential == null) {
      return Uni.createFrom().item(identity);
    }
    X509Certificate certificate = credential.getCertificate();
    // a registry-backed directory may block on the database
    return context.runBlocking(() -> nodes.isKnownNode(commonName(certificate), dnsNames(certificate))
        ? QuarkusSecurityIdentity.builder(identity).addRole(ROLE).build()
        : identity);
  }

  static String commonName(X509Certificate certificate) {
    try {
      for (Rdn rdn : new LdapName(certificate.getSubjectX500Principal().getName()).getRdns()) {
        if ("CN".equalsIgnoreCase(rdn.getType())) {
          return rdn.getValue().toString();
        }
      }
    } catch (InvalidNameException e) {
      // no usable CN
    }
    return null;
  }

  static Set<String> dnsNames(X509Certificate certificate) {
    Set<String> names = new HashSet<>();
    try {
      Collection<List<?>> alternatives = certificate.getSubjectAlternativeNames();
      if (alternatives != null) {
        for (List<?> alternative : alternatives) {
          if (alternative.size() == 2 && Integer.valueOf(SAN_DNS_NAME).equals(alternative.get(0))) {
            names.add(String.valueOf(alternative.get(1)));
          }
        }
      }
    } catch (CertificateParsingException e) {
      // no usable SANs
    }
    return names;
  }
}
