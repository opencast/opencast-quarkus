package org.opencastproject.node.security;

import java.util.Set;

/**
 * Decides whether the holder of a (TLS-validated) client certificate is a node of this cluster (ADR-0006, decision 3:
 * the certificate's host name must match the service registry host). The default accepts every certificate that the
 * TLS trust store accepted, which is right as long as the trust store only holds the cluster's own CA. A
 * service-registry backed implementation replaces it by declaring a bean of this type.
 */
public interface NodeDirectory {

  /**
   * @param commonName the subject CN of the certificate, may be null
   * @param dnsNames the DNS subject alternative names of the certificate
   * @return whether role {@link NodeRoleAugmentor#ROLE} may be granted
   */
  boolean isKnownNode(String commonName, Set<String> dnsNames);
}
