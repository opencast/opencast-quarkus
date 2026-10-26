package org.opencastproject.node.client;

import org.opencastproject.node.security.dev.DevCertificates;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.security.KeyStore;
import java.security.cert.Certificate;

final class TestTls {

  private TestTls() { }

  /** An SSL context trusting one CA and optionally presenting a node certificate. */
  static SSLContext context(DevCertificates.NodeFiles trust, DevCertificates.NodeFiles identity) {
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
      return ssl;
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
