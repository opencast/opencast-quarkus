package org.opencastproject.node.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.node.security.dev.DevCertificateConfigSource;
import org.opencastproject.node.security.dev.DevCertificates;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;

/** The module's default rule: everything below /internal needs a client certificate of the trusted CA. */
@QuarkusTest
class InternalPathMtlsTest {

  @TestHTTPResource(value = "/", tls = true)
  URL base;

  private HttpResponse<String> get(HttpClient client, String path) throws Exception {
    return client.send(HttpRequest.newBuilder(URI.create(base.toString().replaceAll("/$", "") + path)).GET().build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private static Path certs() {
    return Path.of(System.getProperty(DevCertificateConfigSource.DIR));
  }

  @Test
  void nodeCertificateGetsRoleNode() throws Exception {
    var server = DevCertificates.ensure(certs(), "default", "localhost");
    var node = DevCertificates.ensure(certs(), "default", "node-b");
    var response = get(TestTls.client(server, node), "/internal/whoami");
    assertEquals(200, response.statusCode());
    assertTrue(response.body().contains("CN=node-b"), response.body());
    assertTrue(response.body().contains("node=true"), response.body());
  }

  @Test
  void noCertificateIsUnauthorizedOnInternalButExternalIsOpen() throws Exception {
    var server = DevCertificates.ensure(certs(), "default", "localhost");
    var anonymous = TestTls.client(server, null);
    assertEquals(401, get(anonymous, "/internal/whoami").statusCode());
    assertEquals(200, get(anonymous, "/external/hello").statusCode());
  }

  @Test
  void certificateOfAnotherCaGetsNowhere() throws Exception {
    var server = DevCertificates.ensure(certs(), "default", "localhost");
    var foreign = DevCertificates.ensure(certs(), "foreign", "node-x");
    var client = TestTls.client(server, foreign);
    try {
      assertEquals(401, get(client, "/internal/whoami").statusCode());
    } catch (IOException rejectedInHandshake) {
      // equally fine: the connection did not get as far as HTTP
    }
  }

  @Test
  void unknownTlsServerIsNotTrusted() {
    var foreignServer = DevCertificates.ensure(certs(), "foreign", "localhost");
    assertThrows(IOException.class, () -> get(TestTls.client(foreignServer, null), "/external/hello"));
  }
}
