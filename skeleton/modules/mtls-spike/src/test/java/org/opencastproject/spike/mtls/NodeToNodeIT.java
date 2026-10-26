package org.opencastproject.spike.mtls;

import org.opencastproject.node.security.dev.DevCertificateConfigSource;
import org.opencastproject.node.security.dev.DevCertificates;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Two real Quarkus instances (the packaged application, started as separate processes) on separate ports, each with
 * its own node certificate from one development CA. Node B plays the "remote proxy": it calls node A with its client
 * certificate (see SpikeResource#callPeer). Run by the failsafe plugin, after the application was packaged.
 */
class NodeToNodeIT {

  record Node(String name, int port, Process process) {
    String url(String path) {
      return "https://localhost:" + port + path;
    }
  }

  private static final List<Node> nodes = new ArrayList<>();
  private static Node a;
  private static Node b;

  @BeforeAll
  static void startNodes() throws Exception {
    Path certs = Path.of(System.getProperty("certs.dir"));
    // generate up front, so that the two processes do not race for the CA
    DevCertificates.ensure(certs, "default", "node-a");
    DevCertificates.ensure(certs, "default", "node-b");
    a = start("node-a", certs);
    b = start("node-b", certs);
  }

  @AfterAll
  static void stopNodes() {
    nodes.forEach(n -> n.process().destroy());
  }

  private static Node start(String name, Path certs) throws Exception {
    int port;
    try (var socket = new ServerSocket(0)) {
      port = socket.getLocalPort();
    }
    var command = List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
        "-Dquarkus.http.ssl-port=" + port, "-Dopencast.node.name=" + name,
        "-Dopencast.dev-certs.dir=" + certs, "-jar", System.getProperty("runner.jar"));
    Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
    Node node = new Node(name, port, process);
    nodes.add(node);
    var reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
    String line;
    while (System.nanoTime() < deadline && (line = reader.readLine()) != null) {
      if (line.contains("Listening on")) {
        return node;
      }
    }
    throw new IllegalStateException("node " + name + " did not start");
  }

  /** Asks node {@code via} to call {@code url} (as its own client) and returns "status:body". */
  private String callThrough(Node via, String url, boolean withCert) throws Exception {
    var trust = DevCertificates.ensure(Path.of(System.getProperty("certs.dir")), "default", via.name());
    // the caller of /spike/external/call-peer is an ordinary external client: no certificate needed
    var client = TestTls.client(trust, null);
    var request = HttpRequest.newBuilder(URI.create(via.url("/spike/external/call-peer?withCert=" + withCert
        + "&url=" + java.net.URLEncoder.encode(url, java.nio.charset.StandardCharsets.UTF_8))))
        .POST(HttpRequest.BodyPublishers.noBody()).build();
    return client.send(request, HttpResponse.BodyHandlers.ofString()).body();
  }

  @Test
  void nodeBCallsInternalEndpointOfNodeAWithItsCertificate() throws Exception {
    assertEquals("200:CN=node-b", callThrough(b, a.url("/spike/internal/whoami"), true));
  }

  @Test
  void nodeACallsInternalEndpointOfNodeBWithItsCertificate() throws Exception {
    assertEquals("200:CN=node-a", callThrough(a, b.url("/spike/internal/whoami"), true));
  }

  @Test
  void callWithoutCertificateIsRejected() throws Exception {
    assertEquals("401:", callThrough(b, a.url("/spike/internal/whoami"), false));
  }

  @Test
  void externalEndpointNeedsNoCertificate() throws Exception {
    assertEquals("200:hello", callThrough(b, a.url("/spike/external/hello"), false));
  }

  @Test
  void certificateOfAnotherCaDoesNotGetIn() throws Exception {
    Path certs = TestTlsPaths.certs();
    var trust = DevCertificates.ensure(certs, "default", "node-a");
    var foreign = DevCertificates.ensure(certs, "foreign", "node-b");
    var client = TestTls.client(trust, foreign);
    var request = HttpRequest.newBuilder(URI.create(a.url("/spike/internal/whoami"))).GET().build();
    try {
      assertEquals(401, client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode());
    } catch (IOException rejected) {
      // a rejected handshake is as good
    }
  }

  private static final class TestTlsPaths {
    static Path certs() {
      return Path.of(System.getProperty("certs.dir"));
    }
  }
}
