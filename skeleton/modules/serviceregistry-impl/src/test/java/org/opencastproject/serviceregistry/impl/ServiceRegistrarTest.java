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

package org.opencastproject.serviceregistry.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.persistence.DBSessionFactory;
import org.opencastproject.serviceregistry.api.ServiceRegistry;
import org.opencastproject.serviceregistry.ext.RegisteredService;

import io.quarkus.test.junit.QuarkusTest;

import jakarta.inject.Inject;
import jakarta.ws.rs.Path;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Registration by annotation (ADR-0006, decision 2) replaces the RestServiceTracker. */
@QuarkusTest
public class ServiceRegistrarTest {

  @Inject
  ServiceRegistrar registrar;

  @Inject
  ServiceRegistry registry;

  @Inject
  DBSessionFactory sessions;

  private Map<String, ServiceRegistrar.Registration> discovered() {
    return registrar.discover().stream()
        .collect(Collectors.toMap(ServiceRegistrar.Registration::type, Function.identity()));
  }

  @Test
  void annotatedResourcesOfTheApplicationAreDiscovered() {
    var found = discovered();

    // the endpoints of this module
    assertEquals("/services", found.get("org.opencastproject.serviceregistry").path());
    assertFalse(found.get("org.opencastproject.serviceregistry").jobProducer());
    assertEquals("/incidents", found.get("org.opencastproject.incident").path());
    var nop = found.get("org.opencastproject.nop");
    assertEquals("/nop", nop.path());
    assertTrue(nop.jobProducer());

    // a test resource: the path comes from @Path, without the /internal prefix
    var annotated = found.get("org.opencastproject.test.annotated");
    assertNotNull(annotated);
    assertEquals("/annotated", annotated.path());
    assertTrue(annotated.jobProducer());

    // publish = false keeps a resource out
    assertNull(found.get("org.opencastproject.test.hidden"));
  }

  @Test
  void discoveredServicesAreRegisteredForThisNodeAndUnregisteredAgain() throws Exception {
    RegistryFixture.clean(sessions);
    String host = registry.getRegistryHostname();
    registry.registerHost(host, "127.0.0.1", "test", 1024, 1, 1f);

    registrar.registerAll(registrar.discover());

    var nop = registry.getServiceRegistration("org.opencastproject.nop", host);
    assertNotNull(nop);
    assertEquals("/nop", nop.getPath());
    assertTrue(nop.isJobProducer());
    assertTrue(nop.isOnline());
    var annotated = registry.getServiceRegistration("org.opencastproject.test.annotated", host);
    assertEquals("/annotated", annotated.getPath());
    assertTrue(annotated.isJobProducer());
    assertFalse(registry.getServiceRegistration("org.opencastproject.serviceregistry", host).isJobProducer());
    assertNull(registry.getServiceRegistration("org.opencastproject.test.hidden", host));

    registrar.unregisterAll();
    assertFalse(registry.getServiceRegistration("org.opencastproject.nop", host).isOnline());
    assertTrue(registrar.registered().isEmpty());
  }

  @Test
  void aTypeWithoutAnyPathIsAnError() {
    @RegisteredService(type = "org.opencastproject.test.nopath")
    class NoPath {
    }
    assertThrows(IllegalStateException.class, () -> ServiceRegistrar.describe(NoPath.class));

    @Path("plain")
    @RegisteredService(type = "org.opencastproject.test.plain")
    class Plain {
    }
    assertEquals("/plain", ServiceRegistrar.describe(Plain.class).path());
    assertNull(ServiceRegistrar.describe(String.class));
  }
}
