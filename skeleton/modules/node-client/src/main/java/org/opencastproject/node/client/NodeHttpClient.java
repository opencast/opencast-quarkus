package org.opencastproject.node.client;

import org.opencastproject.security.api.Organization;
import org.opencastproject.security.api.SecurityConstants;
import org.opencastproject.security.api.SecurityService;
import org.opencastproject.security.api.TrustedHttpClient;
import org.opencastproject.security.api.TrustedHttpClientException;
import org.opencastproject.security.api.User;
import org.opencastproject.serviceregistry.api.ServiceRegistry;

import io.quarkus.tls.TlsConfigurationRegistry;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.apache.http.HttpResponse;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.client.protocol.HttpClientContext;
import org.apache.http.conn.ssl.DefaultHostnameVerifier;
import org.apache.http.conn.ssl.SSLConnectionSocketFactory;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClientBuilder;
import org.apache.http.util.EntityUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.net.ssl.SSLContext;
import java.io.IOException;

/**
 * Node-to-node HTTP client (replaces TrustedHttpClientImpl, ADR-0006). Authentication is the client certificate of the
 * TLS registry configuration {@code node}: there is no digest handshake, no nonce retry and no credentials in the
 * configuration. A single pooled Apache HttpClient 4.5 serves all requests (the old one built a client per request).
 *
 * Every request gets the organization header of the current security context; requests to registered nodes also get the
 * current job id and the user. Requests to other hosts (storage, distribution targets) are sent as they are, over the
 * same TLS settings, so a server that asks for a client certificate sees this node's.
 */
@ApplicationScoped
public class NodeHttpClient implements TrustedHttpClient {

  /** Header carrying the id of the job on whose behalf a request is made (CurrentJobFilter of the old kernel). */
  public static final String CURRENT_JOB_HEADER = "X-Opencast-Matterhorn-Current-Job-Id";

  private static final Logger logger = LoggerFactory.getLogger(NodeHttpClient.class);

  @Inject
  NodeClientConfig config;

  @Inject
  TlsConfigurationRegistry tlsRegistry;

  @Inject
  NodeHosts nodeHosts;

  @Inject
  Instance<SecurityService> securityService;

  @Inject
  Instance<ServiceRegistry> serviceRegistry;

  @Inject
  Instance<RequestCustomizer> customizers;

  private CloseableHttpClient httpClient;

  private synchronized CloseableHttpClient client() throws TrustedHttpClientException {
    if (httpClient == null) {
      try {
        httpClient = HttpClientBuilder.create()
            .setSSLSocketFactory(new SSLConnectionSocketFactory(sslContext(), new DefaultHostnameVerifier()))
            .setMaxConnTotal(config.maxConnections())
            .setMaxConnPerRoute(config.maxConnectionsPerNode())
            .disableCookieManagement()
            .disableAuthCaching()
            .build();
      } catch (Exception e) {
        throw new TrustedHttpClientException(e);
      }
    }
    return httpClient;
  }

  /** The SSL context of the TLS registry configuration; a seam for tests. */
  SSLContext sslContext() throws Exception {
    String name = config.tlsConfiguration();
    var tls = tlsRegistry.get(name);
    if (tls.isPresent()) {
      return tls.get().createSSLContext();
    }
    logger.warn("TLS configuration '{}' does not exist: node requests present no client certificate", name);
    return SSLContext.getDefault();
  }

  @Override
  public HttpResponse execute(HttpUriRequest request) throws TrustedHttpClientException {
    return execute(request, (int) config.connectionTimeout().toMillis(), (int) config.socketTimeout().toMillis());
  }

  @Override
  public HttpResponse execute(HttpUriRequest request, int connectionTimeout, int socketTimeout)
      throws TrustedHttpClientException {
    addContextHeaders(request);
    HttpUriRequest toSend = request;
    for (RequestCustomizer customizer : customizers) {
      toSend = customizer.customize(toSend);
    }
    var context = HttpClientContext.create();
    context.setRequestConfig(RequestConfig.custom().setConnectTimeout(connectionTimeout)
        .setConnectionRequestTimeout(connectionTimeout).setSocketTimeout(socketTimeout).build());
    try {
      return client().execute(toSend, context);
    } catch (IOException | RuntimeException e) {
      // a TrustedHttpClientException keeps the cause that RemoteBase inspects (ConnectException, ...)
      throw e instanceof TrustedHttpClientException ? (TrustedHttpClientException) e
          : new TrustedHttpClientException(e);
    }
  }

  private void addContextHeaders(HttpUriRequest request) {
    boolean node = nodeHosts.contains(request.getURI().getHost());
    if (node) {
      try {
        if (serviceRegistry.isResolvable() && serviceRegistry.get().getCurrentJob() != null) {
          request.setHeader(CURRENT_JOB_HEADER, Long.toString(serviceRegistry.get().getCurrentJob().getId()));
        }
      } catch (RuntimeException e) {
        logger.debug("No current job available", e);
      }
    }
    if (!securityService.isResolvable()) {
      return;
    }
    try {
      Organization organization = securityService.get().getOrganization();
      if (organization != null) {
        request.setHeader(SecurityConstants.ORGANIZATION_HEADER, organization.getId());
        User user = securityService.get().getUser();
        if (node && user != null) {
          request.setHeader(SecurityConstants.USER_HEADER, user.getUsername());
        }
      }
    } catch (IllegalStateException e) {
      logger.debug("No security context for the request to {}", request.getURI());
    }
  }

  @Override
  public void close(HttpResponse response) throws IOException {
    if (response == null) {
      logger.debug("Can not close a null response");
      return;
    }
    EntityUtils.consumeQuietly(response.getEntity());
    if (response instanceof CloseableHttpResponse) {
      ((CloseableHttpResponse) response).close();
    }
  }

  @PreDestroy
  synchronized void shutdown() {
    if (httpClient != null) {
      try {
        httpClient.close();
      } catch (IOException e) {
        logger.debug("Closing the http client failed", e);
      }
      httpClient = null;
    }
  }
}
