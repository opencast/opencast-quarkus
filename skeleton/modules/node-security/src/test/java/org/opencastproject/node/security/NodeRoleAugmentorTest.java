package org.opencastproject.node.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.node.security.dev.DevCertificates;

import io.quarkus.security.credential.CertificateCredential;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.smallrye.mutiny.Uni;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.security.Principal;
import java.util.Set;

class NodeRoleAugmentorTest {

  @TempDir
  Path dir;

  private SecurityIdentity augment(NodeDirectory directory, SecurityIdentity identity) {
    var augmentor = new NodeRoleAugmentor();
    augmentor.nodes = directory;
    return augmentor.augment(identity, new io.quarkus.security.identity.AuthenticationRequestContext() {
      @Override
      public Uni<SecurityIdentity> runBlocking(java.util.function.Supplier<SecurityIdentity> function) {
        return Uni.createFrom().item(function);
      }
    }).await().indefinitely();
  }

  private SecurityIdentity certificateIdentity() throws Exception {
    var files = DevCertificates.ensure(dir, "ca", "worker-1");
    Principal principal = () -> "CN=worker-1";
    return QuarkusSecurityIdentity.builder().setPrincipal(principal)
        .addCredential(new CertificateCredential(DevCertificates.readCertificate(files.cert()))).build();
  }

  @Test
  void passesCommonNameAndDnsNamesToTheDirectoryAndGrantsTheRole() throws Exception {
    var seen = new String[1];
    Set<String>[] names = new Set[1];
    var result = augment((cn, dns) -> {
      seen[0] = cn;
      names[0] = dns;
      return true;
    }, certificateIdentity());
    assertTrue(result.hasRole(NodeRoleAugmentor.ROLE));
    assertEquals("worker-1", seen[0]);
    assertTrue(names[0].containsAll(Set.of("localhost", "worker-1")), names[0].toString());
  }

  @Test
  void unknownNodeGetsNoRole() throws Exception {
    assertFalse(augment((cn, dns) -> false, certificateIdentity()).hasRole(NodeRoleAugmentor.ROLE));
  }

  @Test
  void anonymousAndNonCertificateIdentitiesAreLeftAlone() {
    var anonymous = QuarkusSecurityIdentity.builder().setAnonymous(true).build();
    assertFalse(augment((cn, dns) -> true, anonymous).hasRole(NodeRoleAugmentor.ROLE));
    Principal principal = () -> "someone";
    var password = QuarkusSecurityIdentity.builder().setPrincipal(principal).build();
    assertFalse(augment((cn, dns) -> true, password).hasRole(NodeRoleAugmentor.ROLE));
  }
}
