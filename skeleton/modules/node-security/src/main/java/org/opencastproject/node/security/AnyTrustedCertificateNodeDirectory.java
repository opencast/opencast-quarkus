package org.opencastproject.node.security;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.Set;

/** Default {@link NodeDirectory}: every certificate accepted by the TLS trust store identifies a node. */
@ApplicationScoped
@DefaultBean
public class AnyTrustedCertificateNodeDirectory implements NodeDirectory {

  @Override
  public boolean isKnownNode(String commonName, Set<String> dnsNames) {
    return true;
  }
}
