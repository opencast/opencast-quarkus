package org.opencastproject.spike.mtls;

import org.opencastproject.node.security.dev.DevCertificateConfigSource;
import org.opencastproject.node.security.dev.DevCertificates;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.net.http.HttpClient;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.Certificate;

/** HTTP clients for tests: trusting one CA, optionally presenting a node certificate. */
final class TestTls {

  private TestTls() { }

  /** The directory the server under test generated its certificates in. */
  static Path certsDir() {
    return Path.of(System.getProperty(DevCertificateConfigSource.DIR));
  }

  static HttpClient client(DevCertificates.NodeFiles trust, DevCertificates.NodeFiles identity) {
    try {
      var trustStore = KeyStore.getInstance("PKCS12");
      trustStore.load(null, null);
      trustStore.setCertificateEntry("ca", DevCertificates.readCertificate(trust.ca()));
      var tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
      tmf.init(trustStore);

      KeyManagerFactory kmf = null;
      if (identity != null) {
        var keyStore = KeyStore.getInstance("PKCS12");
        keyStore.load(null, null);
        keyStore.setKeyEntry("node", DevCertificates.readKey(identity.key()), new char[0],
            new Certificate[] {DevCertificates.readCertificate(identity.cert())});
        kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(keyStore, new char[0]);
      }
      var ssl = SSLContext.getInstance("TLS");
      ssl.init(kmf == null ? null : kmf.getKeyManagers(), tmf.getTrustManagers(), null);
      return HttpClient.newBuilder().sslContext(ssl).build();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
