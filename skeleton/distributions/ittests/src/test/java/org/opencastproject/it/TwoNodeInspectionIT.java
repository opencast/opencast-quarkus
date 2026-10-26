/*
 * Licensed to The Apereo Foundation under one or more contributor license
 * agreements. See the NOTICE file distributed with this work for additional
 * information regarding copyright ownership.
 *
 *
 * The Apereo Foundation licenses this file to you under the Educational
 * Community License, Version 2.0 (the "License"); you may not use this file
 * except in compliance with the License. You may obtain a copy of the License
 * at:
 *
 *   http://opensource.org/licenses/ecl2.txt
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.  See the
 * License for the specific language governing permissions and limitations under
 * the License.
 *
 */

package org.opencastproject.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.opencastproject.node.security.dev.DevCertificates;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.w3c.dom.Document;
import org.xml.sax.InputSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Phase 1 milestone: an admin node and a worker node as two JVM processes with different node certificates, sharing a
 * database and a storage directory. An inspection job is created on the admin node, travels to the worker over mTLS
 * (the remote proxy calls the worker, the dispatcher dispatches the job to it), runs ffprobe there and the result
 * comes back through the shared registry.
 *
 * <p>The distributions must be packaged ({@code ./mvnw -Ptwo-node verify -pl distributions/ittests -am} does it).
 * Skipped with a message if ffmpeg / ffprobe are not on the PATH.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class TwoNodeInspectionIT {

  private static final String CA = "it";

  private static Path work;
  private static int adminPort;
  private static int workerPort;
  private static Process admin;
  private static Process worker;
  private static HttpClient clientWithoutCertificate;
  private static HttpClient clientOfOtherCa;
  private static HttpClient nodeClient;
  private static String mediaUri;
  private static long jobId;
  private static boolean workerKilled;
  private static volatile Exception lastConnectError;

  @BeforeAll
  static void startNodes() throws Exception {
    assumeTrue(onPath("ffprobe") && onPath("ffmpeg"),
        "SKIPPED: the two-node test needs ffmpeg and ffprobe on the PATH (it generates a test video and inspects it)");
    Path distributions = Paths.get(System.getProperty("distributions.dir", ".."));
    Path adminJar = distributions.resolve("admin/target/quarkus-app/quarkus-run.jar");
    Path workerJar = distributions.resolve("worker/target/quarkus-app/quarkus-run.jar");
    assertTrue(Files.exists(adminJar) && Files.exists(workerJar),
        "package the distributions first: " + adminJar + ", " + workerJar);

    work = Files.createTempDirectory("opencast-two-nodes");
    Path certs = work.resolve("certs");
    adminPort = freePort();
    workerPort = freePort();

    // certificates of the two nodes (the processes create the same files, ensure() is idempotent), of the test as a
    // client, and a client of an unrelated CA
    DevCertificates.NodeFiles client = DevCertificates.ensure(certs, CA, "it-client");
    DevCertificates.NodeFiles stranger = DevCertificates.ensure(certs, "stranger", "it-stranger");
    nodeClient = httpClient(client, client);
    clientWithoutCertificate = httpClient(null, client);
    clientOfOtherCa = httpClient(stranger, client);

    // the worker first: it creates the database and the node certificates, and registers its services
    worker = start("worker", workerJar, workerPort, certs);
    waitFor("worker to listen", Duration.ofSeconds(90), () -> statusOrMinusOne(clientWithoutCertificate, "GET",
        "https://localhost:" + workerPort + "/services/services.json") == 200);
    admin = start("admin", adminJar, adminPort, certs);
    waitFor("admin to listen", Duration.ofSeconds(90), () -> statusOrMinusOne(clientWithoutCertificate, "GET",
        "https://localhost:" + adminPort + "/services/services.json") == 200);
  }

  @AfterAll
  static void stopNodes() throws Exception {
    for (Process p : new Process[] {admin, worker}) {
      if (p != null && p.isAlive()) {
        p.destroy();
      }
    }
    for (Process p : new Process[] {admin, worker}) {
      if (p != null && !p.waitFor(30, TimeUnit.SECONDS)) {
        p.destroyForcibly();
      }
    }
    if (work != null) {
      System.out.println("[two-node IT] logs and data of the nodes: " + work);
    }
  }

  @Test
  @Order(1)
  void workerRegisteredItsServicesAndBothHostsAreKnown() throws Exception {
    String adminUrl = "https://localhost:" + adminPort;
    String workerUrl = "https://localhost:" + workerPort;
    waitFor("the worker's inspection service in the registry seen from the admin node", Duration.ofSeconds(60), () -> {
      String services = get(nodeClient, adminUrl + "/services/services.json");
      return services.contains("\"type\":\"org.opencastproject.inspection\"") && services.contains(workerUrl);
    });
    String hosts = get(nodeClient, adminUrl + "/internal/services/hosts.json");
    assertTrue(hosts.contains("\"base_url\":\"" + workerUrl + "\"") && hosts.contains("\"node_name\":\"worker\""),
        "worker host registration: " + hosts);
    assertTrue(hosts.contains("\"base_url\":\"" + adminUrl + "\"") && hosts.contains("\"node_name\":\"admin\""),
        "admin host registration: " + hosts);
    // the admin node does not run the inspection service itself, only the proxy
    assertTrue(!get(nodeClient, adminUrl + "/services/services.json").contains(
        "\"type\":\"org.opencastproject.inspection\",\"host\":\"" + adminUrl), "inspection is registered on admin");
  }

  @Test
  @Order(2)
  void internalEndpointsNeedTheNodeCertificate() throws Exception {
    String dispatch = "https://localhost:" + workerPort + "/internal/inspection/dispatch";
    assertEquals(401, status(clientWithoutCertificate, "HEAD", dispatch), "without client certificate");
    assertEquals(401, status(clientWithoutCertificate, "GET",
        "https://localhost:" + workerPort + "/internal/inspection/inspect?uri=http://x/y.mp4"), "inspect without cert");
    assertEquals(401, status(clientWithoutCertificate, "GET",
        "https://localhost:" + adminPort + "/internal/services/hosts.json"), "admin, without client certificate");
    // a certificate of another CA is refused during the handshake or by the 401 (depends on the TLS stack)
    try {
      assertEquals(401, status(clientOfOtherCa, "HEAD", dispatch), "certificate of another CA");
    } catch (IOException expected) {
      // handshake failure
    }
    assertEquals(200, status(nodeClient, "HEAD", dispatch), "with a certificate of the cluster CA");
    // external endpoints stay open for clients without certificate
    assertEquals(200, status(clientWithoutCertificate, "GET",
        "https://localhost:" + adminPort + "/services/services.json"));
  }

  @Test
  @Order(3)
  void inspectionJobFromAdminIsRunByTheWorker() throws Exception {
    // a small video with audio, generated by ffmpeg
    Path video = work.resolve("testsrc.mp4");
    run("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "testsrc=duration=2:size=320x240:rate=25", "-f", "lavfi",
        "-i", "sine=frequency=440:duration=2", "-shortest", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac",
        video.toString());

    // put it into the working file repository of the admin node (the node endpoint of the repository)
    String boundary = "----oc" + UUID.randomUUID();
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"testsrc.mp4\"\r\n"
        + "Content-Type: video/mp4\r\n\r\n").getBytes(StandardCharsets.UTF_8));
    body.write(Files.readAllBytes(video));
    body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
    HttpResponse<String> put = nodeClient.send(HttpRequest.newBuilder(URI.create("https://localhost:" + adminPort
        + "/internal/files/mediapackage/" + UUID.randomUUID() + "/" + UUID.randomUUID()))
        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
        .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build(), HttpResponse.BodyHandlers.ofString());
    assertEquals(200, put.statusCode(), put.body());
    mediaUri = put.body().trim();
    assertTrue(mediaUri.startsWith("https://localhost:" + adminPort + "/files/"), mediaUri);

    // submit the job on the admin node: its remote proxy calls the worker over mTLS
    HttpResponse<String> submitted = send(clientWithoutCertificate, "GET", "https://localhost:" + adminPort
        + "/dev/inspect?uri=" + java.net.URLEncoder.encode(mediaUri, StandardCharsets.UTF_8));
    assertEquals(200, submitted.statusCode(), submitted.body());
    Document job = xml(submitted.body());
    jobId = Long.parseLong(job.getDocumentElement().getAttribute("id"));
    assertTrue(jobId > 0, submitted.body());

    // the dispatcher of the admin node dispatches it to the worker, which runs ffprobe
    String[] last = new String[1];
    waitFor("job " + jobId + " to finish", Duration.ofSeconds(90), () -> {
      last[0] = get(clientWithoutCertificate, "https://localhost:" + adminPort + "/dev/job/" + jobId);
      return last[0].contains("status=\"FINISHED\"") || last[0].contains("status=\"FAILED\"");
    });
    Document finished = xml(last[0]);
    assertEquals("FINISHED", finished.getDocumentElement().getAttribute("status"), last[0]);
    assertEquals("org.opencastproject.inspection", finished.getDocumentElement().getAttribute("type"));
    assertEquals("Inspect", text(finished, "operation"));
    // the host that processed the job is the worker, not the admin node
    assertEquals("https://localhost:" + workerPort, text(finished, "processingHost"), last[0]);
    // payload: the inspected track (XML-escaped in the job)
    String payload = text(finished, "payload");
    assertNotNull(payload);
    assertTrue(payload.contains("<track") && payload.contains("video/mp4") || payload.contains("video/mp4"), payload);
    assertTrue(payload.contains("<video") && payload.contains("<audio"), "video and audio stream: " + payload);
    assertTrue(payload.contains("<resolution>320x240</resolution>"), "frame size of the video: " + payload);
    assertTrue(payload.contains("<framerate>25.0</framerate>"), "frame rate of the video: " + payload);
    assertTrue(payload.contains("<duration>"), payload);
  }

  @Test
  @Order(4)
  void heartbeatMarksAKilledWorkerOffline() throws Exception {
    String adminUrl = "https://localhost:" + adminPort;
    String workerUrl = "https://localhost:" + workerPort;
    // the heartbeat (HEAD <service>/dispatch every second in this test) keeps a live service online ...
    String services = get(nodeClient, adminUrl + "/services/services.json");
    assertTrue(services.contains("\"host\":\"" + workerUrl + "\",\"path\":\"/inspection\",\"active\":true,\"online\":true"),
        services);
    // ... and notices when the node disappears without unregistering
    workerKilled = true;
    worker.destroyForcibly();
    worker.waitFor(30, TimeUnit.SECONDS);
    waitFor("the heartbeat to mark the worker's inspection service offline", Duration.ofSeconds(60), () -> {
      String now = get(nodeClient, adminUrl + "/services/services.json");
      int at = now.indexOf("\"host\":\"" + workerUrl + "\",\"path\":\"/inspection\"");
      return at < 0 || now.substring(at, now.indexOf('}', at)).contains("\"online\":false");
    });
  }

  // ---- helpers ------------------------------------------------------------------------------------------------

  private static Process start(String name, Path jar, int port, Path certs) throws IOException {
    Path nodeDir = work.resolve("nodes/" + name);
    Files.createDirectories(nodeDir);
    List<String> command = new ArrayList<>(List.of(
        Paths.get(System.getProperty("java.home"), "bin", "java").toString(),
        "-Xmx512m",
        "-Dquarkus.http.ssl-port=" + port,
        "-Dopencast.node.name=" + name,
        "-Dopencast.dev-certs.dir=" + certs,
        "-Dopencast.dev-certs.ca=" + CA,
        "-Dopencast.storage.dir=" + work.resolve("storage"),
        "-Dopencast.node.dir=" + nodeDir,
        "-Dopencast.service-registry.heartbeat-interval=1s",
        "-jar", jar.toString()));
    ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true)
        .redirectOutput(nodeDir.resolve(name + ".log").toFile());
    return builder.start();
  }

  private static boolean onPath(String program) {
    try {
      Process p = new ProcessBuilder(program, "-version").redirectErrorStream(true)
          .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
      return p.waitFor() == 0;
    } catch (Exception e) {
      return false;
    }
  }

  private static void run(String... command) throws Exception {
    Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
    String output = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    assertEquals(0, p.waitFor(), String.join(" ", command) + ": " + output);
  }

  private static int freePort() throws IOException {
    try (ServerSocket socket = new ServerSocket(0)) {
      return socket.getLocalPort();
    }
  }

  private static void waitFor(String what, Duration timeout, Supplier<Boolean> condition) throws Exception {
    long end = System.nanoTime() + timeout.toNanos();
    Throwable last = null;
    while (System.nanoTime() < end) {
      try {
        if (condition.get()) {
          return;
        }
        last = null;
      } catch (RuntimeException e) {
        last = e;
      }
      for (Process p : new Process[] {admin, worker}) {
        if (p != null && !p.isAlive() && !(p == worker && workerKilled)) {
          throw new AssertionError("a node process died while waiting for " + what + ", see the logs in " + work);
        }
      }
      Thread.sleep(500);
    }
    throw new AssertionError("timeout waiting for " + what + " (logs in " + work + ")", last != null ? last : lastConnectError);
  }

  private static HttpClient httpClient(DevCertificates.NodeFiles identity, DevCertificates.NodeFiles trust)
      throws Exception {
    CertificateFactory factory = CertificateFactory.getInstance("X.509");
    KeyStore trustStore = KeyStore.getInstance("PKCS12");
    trustStore.load(null);
    try (var in = Files.newInputStream(trust.ca())) {
      trustStore.setCertificateEntry("ca", factory.generateCertificate(in));
    }
    TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
    tmf.init(trustStore);
    KeyManagerFactory kmf = null;
    if (identity != null) {
      KeyStore keyStore = KeyStore.getInstance("PKCS12");
      keyStore.load(null);
      Certificate cert;
      try (var in = Files.newInputStream(identity.cert())) {
        cert = factory.generateCertificate(in);
      }
      String pem = Files.readString(identity.key()).replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "");
      var key = KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)));
      keyStore.setKeyEntry("node", key, new char[0], new Certificate[] {cert});
      kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
      kmf.init(keyStore, new char[0]);
    }
    SSLContext context = SSLContext.getInstance("TLS");
    context.init(kmf == null ? null : kmf.getKeyManagers(), tmf.getTrustManagers(), null);
    return HttpClient.newBuilder().sslContext(context).connectTimeout(Duration.ofSeconds(10)).build();
  }

  private static HttpResponse<String> send(HttpClient client, String method, String url) throws IOException {
    try {
      return client.send(HttpRequest.newBuilder(URI.create(url)).method(method, HttpRequest.BodyPublishers.noBody())
          .timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.ofString());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IOException(e);
    }
  }

  private static int status(HttpClient client, String method, String url) throws IOException {
    return send(client, method, url).statusCode();
  }

  /** The status code, -1 if the server cannot be reached (yet). */
  private static int statusOrMinusOne(HttpClient client, String method, String url) {
    try {
      return status(client, method, url);
    } catch (IOException e) {
      lastConnectError = e;
      return -1;
    }
  }

  private static String get(HttpClient client, String url) {
    try {
      HttpResponse<String> response = send(client, "GET", url);
      assertEquals(200, response.statusCode(), url + ": " + response.body());
      return response.body();
    } catch (IOException e) {
      throw new IllegalStateException(url + ": " + e, e);
    }
  }

  private static Document xml(String text) throws Exception {
    return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new InputSource(new StringReader(text)));
  }

  private static String text(Document doc, String element) {
    var nodes = doc.getElementsByTagName(element);
    return nodes.getLength() == 0 ? null : nodes.item(0).getTextContent();
  }
}
