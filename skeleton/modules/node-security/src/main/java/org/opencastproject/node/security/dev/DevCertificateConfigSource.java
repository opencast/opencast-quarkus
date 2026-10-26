package org.opencastproject.node.security.dev;

import org.eclipse.microprofile.config.spi.ConfigSource;
import org.eclipse.microprofile.config.spi.ConfigSourceProvider;

import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/**
 * Supplies the TLS registry configuration "node" from generated development certificates, if (and only if) the
 * system property {@code opencast.dev-certs.dir} is set. Needs {@code opencast.node.name} for the certificate CN.
 * Because it is a config source, the same mechanism serves dev mode, {@code @QuarkusTest} and node processes started
 * by integration tests; production sets {@code quarkus.tls.node.*} itself.
 */
public class DevCertificateConfigSource implements ConfigSourceProvider {

  public static final String DIR = "opencast.dev-certs.dir";
  public static final String CA = "opencast.dev-certs.ca";
  public static final String NODE = "opencast.node.name";

  @Override
  public Iterable<ConfigSource> getConfigSources(ClassLoader classLoader) {
    String dir = System.getProperty(DIR);
    if (dir == null) {
      return Set.of();
    }
    var files = DevCertificates.ensure(Path.of(dir), System.getProperty(CA, "default"),
        System.getProperty(NODE, "localhost"));
    Map<String, String> properties = Map.of(
        "quarkus.tls.node.key-store.pem.0.cert", files.cert().toString(),
        "quarkus.tls.node.key-store.pem.0.key", files.key().toString(),
        "quarkus.tls.node.trust-store.pem.certs", files.ca().toString());
    return Set.of(new ConfigSource() {
      @Override
      public Map<String, String> getProperties() {
        return properties;
      }

      @Override
      public Set<String> getPropertyNames() {
        return properties.keySet();
      }

      @Override
      public String getValue(String name) {
        return properties.get(name);
      }

      @Override
      public String getName() {
        return "opencast-dev-certificates";
      }

      @Override
      public int getOrdinal() {
        return 260; // above application.properties (250), below system properties (400)
      }
    });
  }
}
