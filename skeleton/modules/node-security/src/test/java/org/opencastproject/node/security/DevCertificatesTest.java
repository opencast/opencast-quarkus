package org.opencastproject.node.security;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.node.security.dev.DevCertificates;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.cert.CertPathValidatorException;
import java.security.cert.CertificateFactory;
import java.security.cert.PKIXParameters;
import java.security.cert.TrustAnchor;
import java.security.cert.CertPathValidator;
import java.util.List;
import java.util.Set;

class DevCertificatesTest {

  @TempDir
  Path dir;

  @Test
  void nodeCertificateIsIssuedByTheCaAndUsableForServerAndClient() throws Exception {
    var files = DevCertificates.ensure(dir, "default", "node-a");
    var ca = DevCertificates.readCertificate(files.ca());
    var node = DevCertificates.readCertificate(files.cert());

    assertTrue(ca.getBasicConstraints() >= 0, "CA:TRUE expected");
    assertEquals(-1, node.getBasicConstraints());
    assertEquals(ca.getSubjectX500Principal(), node.getIssuerX500Principal());
    assertEquals("CN=node-a", node.getSubjectX500Principal().getName());
    assertEquals(List.of("1.3.6.1.5.5.7.3.1", "1.3.6.1.5.5.7.3.2"), node.getExtendedKeyUsage());
    var sans = node.getSubjectAlternativeNames().stream().map(s -> String.valueOf(s.get(1))).toList();
    assertTrue(sans.containsAll(List.of("localhost", "node-a", "127.0.0.1")), sans.toString());
    node.verify(ca.getPublicKey());
    assertNotNull(DevCertificates.readKey(files.key()));

    // the JDK accepts the chain with the CA as trust anchor (it rejects anchors that are not CA certificates)
    var params = new PKIXParameters(Set.of(new TrustAnchor(ca, null)));
    params.setRevocationEnabled(false);
    CertPathValidator.getInstance("PKIX").validate(
        CertificateFactory.getInstance("X.509").generateCertPath(List.of(node)), params);
  }

  @Test
  void isIdempotentAndKeepsTheCaForFurtherNodes() throws Exception {
    var first = DevCertificates.ensure(dir, "default", "node-a");
    var again = DevCertificates.ensure(dir, "default", "node-a");
    var other = DevCertificates.ensure(dir, "default", "node-b");
    assertArrayEquals(Files.readAllBytes(first.cert()), Files.readAllBytes(again.cert()));
    assertArrayEquals(Files.readAllBytes(first.ca()), Files.readAllBytes(other.ca()));
    assertNotEquals(Files.readString(first.cert()), Files.readString(other.cert()));
  }

  @Test
  void differentCaNamesGiveIndependentCas() throws Exception {
    var good = DevCertificates.ensure(dir, "default", "node-a");
    var foreign = DevCertificates.ensure(dir, "foreign", "node-a");
    var node = DevCertificates.readCertificate(foreign.cert());
    assertNotEquals(Files.readString(good.ca()), Files.readString(foreign.ca()));
    assertThrows(Exception.class, () -> node.verify(DevCertificates.readCertificate(good.ca()).getPublicKey()));
    var params = new PKIXParameters(Set.of(new TrustAnchor(DevCertificates.readCertificate(good.ca()), null)));
    params.setRevocationEnabled(false);
    assertThrows(CertPathValidatorException.class, () -> CertPathValidator.getInstance("PKIX").validate(
        CertificateFactory.getInstance("X.509").generateCertPath(List.of(node)), params));
  }
}
