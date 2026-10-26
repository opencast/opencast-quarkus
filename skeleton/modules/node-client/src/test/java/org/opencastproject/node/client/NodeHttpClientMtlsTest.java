package org.opencastproject.node.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.node.security.dev.DevCertificateConfigSource;
import org.opencastproject.node.security.dev.DevCertificates;
import org.opencastproject.security.api.SecurityService;
import org.opencastproject.security.api.TrustedHttpClientException;
import org.opencastproject.serviceregistry.api.ServiceRegistry;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.util.EntityUtils;
import org.junit.jupiter.api.Test;

import javax.net.ssl.SSLContext;
import java.net.URL;
import java.nio.file.Path;

/**
 * The client against a Quarkus server that requires client certificates for /internal/**: the client of the TLS
 * registry configuration "node" gets in, one without certificate or with a certificate of another CA does not.
 */
@QuarkusTest
class NodeHttpClientMtlsTest {

  @TestHTTPResource(value = "/", tls = true)
  URL base;

  @Inject
  NodeHttpClient nodeClient;

  @Inject
  NodeClientConfig config;

  @Inject
  io.quarkus.tls.TlsConfigurationRegistry registry;

  @Inject
  NodeHosts nodeHosts;

  @Inject
  Instance<SecurityService> securityService;

  @Inject
  Instance<ServiceRegistry> serviceRegistry;

  @Inject
  Instance<RequestCustomizer> customizers;

  private String url(String path) {
    return base.toString().replaceAll("/$", "") + path;
  }

  private static Path certs() {
    return Path.of(System.getProperty(DevCertificateConfigSource.DIR));
  }

  /** A client like the CDI one, but with a hand-made SSL context. */
  private NodeHttpClient clientWith(SSLContext ssl) {
    var client = new NodeHttpClient() {
      @Override
      SSLContext sslContext() {
        return ssl;
      }
    };
    client.config = config;
    client.tlsRegistry = registry;
    client.nodeHosts = nodeHosts;
    client.securityService = securityService;
    client.serviceRegistry = serviceRegistry;
    client.customizers = customizers;
    return client;
  }

  private static String body(HttpResponse response) throws Exception {
    return EntityUtils.toString(response.getEntity());
  }

  @Test
  void clientOfTheNodeTlsConfigurationReachesInternalEndpoints() throws Exception {
    HttpResponse response = nodeClient.execute(new HttpGet(url("/internal/svc/whoami")));
    try {
      assertEquals(200, response.getStatusLine().getStatusCode());
      assertEquals("CN=localhost", body(response));
    } finally {
      nodeClient.close(response);
    }
  }

  @Test
  void postsWorkToo() throws Exception {
    HttpResponse response = nodeClient.execute(new HttpPost(url("/internal/svc/echo-header")), 5000, 5000);
    try {
      assertEquals(200, response.getStatusLine().getStatusCode());
    } finally {
      nodeClient.close(response);
    }
  }

  @Test
  void connectionsAreReusedAfterClose() throws Exception {
    for (int i = 0; i < 30; i++) {
      HttpResponse response = nodeClient.execute(new HttpGet(url("/external/hello")));
      assertEquals("hello", body(response));
      nodeClient.close(response);
    }
  }

  @Test
  void withoutCertificateInternalIsUnauthorizedButExternalIsOpen() throws Exception {
    var server = DevCertificates.ensure(certs(), "default", "localhost");
    var client = clientWith(TestTls.context(server, null));
    HttpResponse internal = client.execute(new HttpGet(url("/internal/svc/whoami")));
    assertEquals(401, internal.getStatusLine().getStatusCode());
    client.close(internal);
    HttpResponse external = client.execute(new HttpGet(url("/external/hello")));
    assertEquals(200, external.getStatusLine().getStatusCode());
    client.close(external);
    client.shutdown();
  }

  @Test
  void certificateOfAnotherCaIsRejected() throws Exception {
    var server = DevCertificates.ensure(certs(), "default", "localhost");
    var foreign = DevCertificates.ensure(certs(), "foreign", "node-x");
    var client = clientWith(TestTls.context(server, foreign));
    try {
      HttpResponse response = client.execute(new HttpGet(url("/internal/svc/whoami")));
      assertEquals(401, response.getStatusLine().getStatusCode());
      client.close(response);
    } catch (TrustedHttpClientException rejectedInHandshake) {
      // equally fine
    }
    client.shutdown();
  }

  @Test
  void serverOfAnotherCaIsNotTrusted() throws Exception {
    var foreignServer = DevCertificates.ensure(certs(), "foreign", "localhost");
    var client = clientWith(TestTls.context(foreignServer, null));
    var e = assertThrows(TrustedHttpClientException.class, () -> client.execute(new HttpGet(url("/external/hello"))));
    assertTrue(e.getCause() instanceof javax.net.ssl.SSLException, String.valueOf(e.getCause()));
    client.shutdown();
  }

  @Test
  void unreachableHostIsReportedAsTrustedHttpClientExceptionWithTheOriginalCause() {
    var e = assertThrows(TrustedHttpClientException.class,
        () -> nodeClient.execute(new HttpGet("https://localhost:1/internal/svc/whoami"), 2000, 2000));
    assertTrue(e.getCause() instanceof java.net.ConnectException, String.valueOf(e.getCause()));
  }
}
