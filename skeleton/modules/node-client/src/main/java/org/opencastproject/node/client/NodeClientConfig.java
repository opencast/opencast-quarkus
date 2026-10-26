package org.opencastproject.node.client;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

import java.time.Duration;

/**
 * Configuration of the node-to-node HTTP client. Replaces the digest settings of the old TrustedHttpClientImpl
 * ({@code org.opencastproject.security.digest.user|pass|nonce.*}): nodes authenticate with the client certificate of
 * the TLS registry configuration named by {@link #tlsConfiguration()}.
 */
@ConfigMapping(prefix = "opencast.node.client")
public interface NodeClientConfig {

  /** Name of the Quarkus TLS registry configuration holding this node's key store and the cluster CA. */
  @WithDefault("node")
  String tlsConfiguration();

  /** Time until a connection attempt (and the wait for a pooled connection) fails. Old: 60 s fixed. */
  @WithDefault("60s")
  Duration connectionTimeout();

  /** Maximum time between two packets before a request fails. Old: 300 s fixed. */
  @WithDefault("300s")
  Duration socketTimeout();

  /** Maximum number of pooled connections to all nodes together. */
  @WithDefault("100")
  int maxConnections();

  /** Maximum number of pooled connections to one node. */
  @WithDefault("20")
  int maxConnectionsPerNode();

  /** How long the set of known node host names is cached; it decides which targets receive the user headers. */
  @WithDefault("60s")
  Duration nodeHostCacheTtl();
}
