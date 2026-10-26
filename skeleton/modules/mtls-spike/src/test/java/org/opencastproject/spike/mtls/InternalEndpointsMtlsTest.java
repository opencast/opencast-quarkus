package org.opencastproject.spike.mtls;

import org.opencastproject.node.security.dev.DevCertificateConfigSource;
import org.opencastproject.node.security.dev.DevCertificates;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * P0-10 acceptance: every endpoint that contract/endpoints.yaml classifies as {@code internal} must be unreachable
 * without a valid client certificate (ADR-0006). The inventory is read at test time, so a new or reclassified
 * internal endpoint that the rules in application.properties do not cover makes this test fail. Stub routes
 * (StubRoutes) stand in for the services that are not ported yet.
 *
 * For each internal endpoint: no certificate -> 401; certificate of a foreign CA -> TLS handshake fails;
 * certificate of the trusted CA -> reaches the (stub) endpoint. External endpoints must stay open without a
 * certificate, otherwise the rules would lock out browsers, capture agents and API clients.
 */
@QuarkusTest
class InternalEndpointsMtlsTest {

  @TestHTTPResource(value = "/", tls = true)
  URL base;

  HttpClient anonymous;
  HttpClient trustedNode;
  HttpClient foreignNode;

  @BeforeEach
  void clients() {
    var dir = TestTls.certsDir();
    var server = DevCertificates.ensure(dir, "default", System.getProperty(DevCertificateConfigSource.NODE));
    var node = DevCertificates.ensure(dir, "default", "node-client");
    var foreign = DevCertificates.ensure(dir, "foreign", "node-client");
    anonymous = TestTls.client(server, null);
    trustedNode = TestTls.client(server, node);
    // trusts the real CA (so the handshake gets as far as client authentication) but presents a certificate of another CA
    foreignNode = TestTls.client(server, foreign);
  }

  private int status(HttpClient client, Contract.Endpoint e, String path) throws Exception {
    String method = "*".equals(e.method()) ? "GET" : e.method();
    var request = HttpRequest.newBuilder(URI.create(base.toString().replaceAll("/$", "") + Contract.concrete(path)))
        .method(method, HttpRequest.BodyPublishers.noBody()).build();
    return client.send(request, java.net.http.HttpResponse.BodyHandlers.discarding()).statusCode();
  }

  /** The foreign client holds a certificate the server does not trust: no handshake, or no access. */
  private int statusOrRejected(HttpClient client, Contract.Endpoint e, String path) throws Exception {
    try {
      return status(client, e, path);
    } catch (IOException rejected) {
      return 401;
    }
  }

  private static List<Contract.Endpoint> endpoints(String classification) {
    return Contract.read().stream().filter(e -> classification.equals(e.classification())
        && !e.startsWithVariable()).toList();
  }

  @Test
  void inventoryIsRead() {
    // guards against a parser that silently returns nothing (which would make the other tests pass vacuously)
    assertTrue(endpoints("internal").size() > 150, "internal endpoints read: " + endpoints("internal").size());
    assertTrue(endpoints("external").size() > 300, "external endpoints read: " + endpoints("external").size());
    assertTrue(Contract.read().stream().anyMatch(e -> e.internalPath() != null), "no /internal aliases read");
  }

  /** Every path that must be restricted: the /internal aliases and the internal endpoints that stay on their path. */
  @TestFactory
  Stream<DynamicTest> restrictedPathsNeedAClientCertificate() {
    return Contract.read().stream().filter(e -> !e.startsWithVariable()).flatMap(e -> e.served().stream()
        .filter(Contract.Served::needsCertificate).map(s -> DynamicTest.dynamicTest(e.method() + " " + s.path(), () -> {
          assertEquals(401, status(anonymous, e, s.path()), "reachable without client certificate: " + s.path()
              + " (" + e.source() + ")");
          assertEquals(401, statusOrRejected(foreignNode, e, s.path()), "reachable with a certificate of an "
              + "untrusted CA: " + s.path() + " (" + e.source() + ")");
          assertEquals(200, status(trustedNode, e, s.path()), "not reachable with a valid node certificate: "
              + s.path());
        })));
  }

  /** The acceptance criterion in its plain form: whatever is classified internal answers nobody without a node certificate. */
  @TestFactory
  Stream<DynamicTest> internalEndpointsAreNotReachableWithoutCertificate() {
    return endpoints("internal").stream().map(e -> DynamicTest.dynamicTest(e.method() + " " + e.path(), () -> {
      assertTrue(e.internalPath() == null || e.internalPath().startsWith("/internal/"), "alias outside /internal: " + e);
      // an internal endpoint is served at its alias, or (without alias) at its own path, never open
      for (Contract.Served s : e.served()) {
        assertTrue(s.needsCertificate(), "internal endpoint served as open: " + e);
        assertTrue(status(anonymous, e, s.path()) >= 400, "internal endpoint answers without certificate: " + e);
      }
      // the original path of a moved endpoint is not served any more
      if (e.internalPath() != null) {
        assertTrue(status(anonymous, e, e.path()) >= 400, "moved internal endpoint still answers at " + e.path());
      }
    }));
  }

  @TestFactory
  Stream<DynamicTest> externalEndpointsStayOpen() {
    return endpoints("external").stream().map(e -> DynamicTest.dynamicTest(e.method() + " " + e.path(), () -> {
      assertEquals(200, status(anonymous, e, e.path()), "external endpoint needs a client certificate: " + e
          + " (" + e.source() + ")");
      assertTrue(!e.path().startsWith("/internal/"), "external endpoint below /internal: " + e);
    }));
  }

  /** "unknown" endpoints are not decided yet (contract/unknowns.md); they must not be locked by accident either. */
  @TestFactory
  Stream<DynamicTest> unknownEndpointsAreNotRestrictedYet() {
    return endpoints("unknown").stream().map(e -> DynamicTest.dynamicTest(e.method() + " " + e.path(), () ->
        assertEquals(200, status(anonymous, e, e.path()), "unclassified endpoint became restricted: " + e)));
  }
}
