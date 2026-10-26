package org.opencastproject.node.security.dev;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.cert.CertificateEncodingException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.List;

/**
 * Generates a throw-away development CA and node certificates (PEM) below one directory.
 * For dev mode and tests only; production certificates are provisioned by the operator (ADR-0006).
 */
public final class DevCertificates {

  private DevCertificates() { }

  /** PEM files of one node: certificate (server and client usage), private key (PKCS#8) and the CA certificate. */
  public record NodeFiles(Path cert, Path key, Path ca) { }

  /**
   * Creates the CA {@code ca} and the certificate of {@code node} (CN = node name, SAN localhost / 127.0.0.1) below
   * {@code dir/ca}, unless they exist. Different CA names give independent CAs (used for negative tests).
   * Safe to call from several processes at once.
   */
  public static NodeFiles ensure(Path dir, String ca, String node) {
    Path root = dir.resolve(ca);
    try {
      Files.createDirectories(root);
      try (FileChannel channel = FileChannel.open(root.resolve(".lock"), StandardOpenOption.CREATE,
          StandardOpenOption.WRITE); var lock = channel.lock()) {
        Path caCert = root.resolve("ca.crt");
        Path caKey = root.resolve("ca.key");
        if (!Files.exists(caCert)) {
          KeyPair keys = newKeyPair();
          var name = new X500Name("CN=opencast-dev-" + ca);
          var builder = builder(name, name, keys);
          builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(true));
          builder.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.keyCertSign | KeyUsage.cRLSign));
          writePrivateKey(caKey, keys.getPrivate());
          writeCertificate(caCert, sign(builder, keys.getPrivate()));
        }
        Path cert = root.resolve(node + ".crt");
        Path key = root.resolve(node + ".key");
        if (!Files.exists(cert)) {
          KeyPair keys = newKeyPair();
          var builder = builder(new X500Name("CN=opencast-dev-" + ca), new X500Name("CN=" + node), keys);
          builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(false));
          builder.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.digitalSignature));
          builder.addExtension(Extension.extendedKeyUsage, false, new ExtendedKeyUsage(
              new KeyPurposeId[] {KeyPurposeId.id_kp_serverAuth, KeyPurposeId.id_kp_clientAuth}));
          builder.addExtension(Extension.subjectAlternativeName, false, new GeneralNames(new GeneralName[] {
              new GeneralName(GeneralName.dNSName, "localhost"), new GeneralName(GeneralName.dNSName, node),
              new GeneralName(GeneralName.iPAddress, "127.0.0.1")}));
          builder.addExtension(Extension.authorityKeyIdentifier, false,
              new JcaX509ExtensionUtils().createAuthorityKeyIdentifier(readCertificate(caCert)));
          writePrivateKey(key, keys.getPrivate());
          writeCertificate(cert, sign(builder, readKey(caKey)));
        }
        return new NodeFiles(cert, key, caCert);
      }
    } catch (Exception e) {
      throw new IllegalStateException("cannot generate development certificates in " + root, e);
    }
  }

  private static KeyPair newKeyPair() throws Exception {
    var generator = KeyPairGenerator.getInstance("EC");
    generator.initialize(256);
    return generator.generateKeyPair();
  }

  private static JcaX509v3CertificateBuilder builder(X500Name issuer, X500Name subject, KeyPair keys) {
    Date from = new Date(System.currentTimeMillis() - Duration.ofMinutes(5).toMillis());
    Date to = new Date(System.currentTimeMillis() + Duration.ofDays(30).toMillis());
    return new JcaX509v3CertificateBuilder(issuer, new BigInteger(64, new SecureRandom()), from, to, subject,
        keys.getPublic());
  }

  private static X509Certificate sign(JcaX509v3CertificateBuilder builder, PrivateKey signer) throws Exception {
    return new JcaX509CertificateConverter().getCertificate(
        builder.build(new JcaContentSignerBuilder("SHA256withECDSA").build(signer)));
  }

  private static void writeCertificate(Path file, X509Certificate certificate) throws IOException,
      CertificateEncodingException {
    writePem(file, "CERTIFICATE", certificate.getEncoded());
  }

  private static void writePrivateKey(Path file, PrivateKey key) throws IOException {
    writePem(file, "PRIVATE KEY", key.getEncoded());
  }

  private static void writePem(Path file, String type, byte[] der) throws IOException {
    String body = Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(der);
    Files.writeString(file, "-----BEGIN " + type + "-----\n" + body + "\n-----END " + type + "-----\n");
  }

  public static X509Certificate readCertificate(Path pem) throws Exception {
    try (var in = Files.newInputStream(pem)) {
      return (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(in);
    }
  }

  public static PrivateKey readKey(Path pem) throws Exception {
    byte[] der = Base64.getMimeDecoder().decode(Files.readString(pem)
        .replaceAll("-----(BEGIN|END) PRIVATE KEY-----", ""));
    for (String algorithm : List.of("EC", "RSA")) {
      try {
        return KeyFactory.getInstance(algorithm).generatePrivate(new PKCS8EncodedKeySpec(der));
      } catch (InvalidKeySpecException e) {
        // try the next algorithm
      }
    }
    throw new IOException("unsupported private key in " + pem);
  }
}
