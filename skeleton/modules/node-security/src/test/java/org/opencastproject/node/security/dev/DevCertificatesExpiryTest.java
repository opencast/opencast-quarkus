package org.opencastproject.node.security.dev;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/** Certificates that expired (or are about to) are generated again; a new CA takes the node certificates with it. */
class DevCertificatesExpiryTest {

  @TempDir
  Path dir;

  @Test
  void expiredCertificatesAreReplacedTogetherWithTheCa() throws Exception {
    // valid for an hour only: counts as expired because certificates are renewed a day before they run out
    var shortLived = DevCertificates.ensure(dir, "default", "node-a", Duration.ofHours(1));
    byte[] oldCa = Files.readAllBytes(shortLived.ca());
    byte[] oldNode = Files.readAllBytes(shortLived.cert());

    // another node starts a day later: the CA is generated again, the certificate of node-a (signed by the old CA) goes
    var other = DevCertificates.ensure(dir, "default", "node-b");
    var renewed = DevCertificates.ensure(dir, "default", "node-a");

    assertNotEquals(new String(oldCa), Files.readString(renewed.ca()), "the CA is generated again");
    assertNotEquals(new String(oldNode), Files.readString(renewed.cert()), "the node certificate too");
    var ca = DevCertificates.readCertificate(renewed.ca());
    DevCertificates.readCertificate(renewed.cert()).verify(ca.getPublicKey());
    DevCertificates.readCertificate(other.cert()).verify(ca.getPublicKey());
  }

  @Test
  void validCertificatesAreKept() throws Exception {
    var first = DevCertificates.ensure(dir, "default", "node-a");
    var again = DevCertificates.ensure(dir, "default", "node-a");
    assertArrayEquals(Files.readAllBytes(first.ca()), Files.readAllBytes(again.ca()));
    assertArrayEquals(Files.readAllBytes(first.cert()), Files.readAllBytes(again.cert()));
  }

  @Test
  void caHasASubjectKeyIdentifier() throws Exception {
    // strict X.509 validators (Python 3.13, for the test harness) reject a CA without one
    var files = DevCertificates.ensure(dir, "default", "node-a");
    assertNotNull(DevCertificates.readCertificate(files.ca()).getExtensionValue("2.5.29.14"));
  }
}
