package org.opencastproject.node.client;

import org.opencastproject.serviceregistry.api.HostRegistration;
import org.opencastproject.serviceregistry.api.ServiceRegistry;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * The host names of the registered nodes, from the service registry, cached for a short time (replaces the HostCache of
 * the old TrustedHttpClientImpl, which decided whether digest authentication was used). Identity headers such as the
 * current user are only sent to these hosts.
 */
@ApplicationScoped
public class NodeHosts {

  private static final Logger logger = LoggerFactory.getLogger(NodeHosts.class);

  @Inject
  Instance<ServiceRegistry> serviceRegistry;

  @Inject
  NodeClientConfig config;

  private final Object lock = new Object();
  private Set<String> hosts = Set.of();
  private long lastRefresh;

  public boolean contains(String host) {
    if (host == null) {
      return false;
    }
    synchronized (lock) {
      long now = System.currentTimeMillis();
      if (lastRefresh == 0 || now - lastRefresh > config.nodeHostCacheTtl().toMillis()) {
        refresh();
        lastRefresh = now;
      }
      return hosts.contains(host.toLowerCase(Locale.ROOT));
    }
  }

  private void refresh() {
    Set<String> found = new HashSet<>();
    try {
      if (serviceRegistry.isResolvable()) {
        for (HostRegistration registration : serviceRegistry.get().getHostRegistrations()) {
          // the registry holds protocol://hostname:port
          String host = URI.create(registration.getBaseUrl()).getHost();
          if (host != null) {
            found.add(host.toLowerCase(Locale.ROOT));
          }
        }
      }
    } catch (Exception e) {
      logger.error("Unable to update the node host cache from the service registry", e);
    }
    hosts = found;
  }

  /** Forgets what is cached; the next request asks the registry again. */
  public void invalidate() {
    synchronized (lock) {
      lastRefresh = 0;
    }
  }
}
