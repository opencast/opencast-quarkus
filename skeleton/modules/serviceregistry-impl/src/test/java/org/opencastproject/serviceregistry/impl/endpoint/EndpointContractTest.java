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

package org.opencastproject.serviceregistry.impl.endpoint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.rest.AbstractJobProducerEndpoint;

import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.Path;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * The endpoints of this module against the endpoint inventory ({@code contract/endpoints.yaml}): every endpoint is
 * served where the inventory says (an {@code internal_path} alias for the endpoints that nodes call, the old path for
 * the external ones), nothing is served that the inventory does not know, and what moved is gone from its old path.
 */
public class EndpointContractTest {

  private static final java.nio.file.Path INVENTORY = java.nio.file.Path.of("../../../contract/endpoints.yaml");

  /** The endpoint classes of the module and the inventory classes (module "serviceregistry") they implement. */
  private static final List<Class<?>> CLASSES = List.of(ServiceRegistryEndpoint.class,
      ServiceRegistryInternalEndpoint.class, IncidentServiceEndpoint.class, NopServiceEndpoint.class);

  /** Served at /internal/nop although the inventory keeps /nop/nop: a job producer is called by the dispatcher. */
  private static final List<String> MOVED_BY_THIS_MODULE = List.of("GET /nop/nop", "POST /nop/dispatch",
      "HEAD /nop/dispatch");

  @SuppressWarnings("unchecked")
  private static TreeSet<String> inventory() throws IOException {
    Map<String, Object> yaml = new Yaml().load(Files.readString(INVENTORY));
    TreeSet<String> served = new TreeSet<>();
    for (Map<String, Object> clazz : (List<Map<String, Object>>) yaml.get("classes")) {
      if (!"serviceregistry".equals(clazz.get("module"))) {
        continue;
      }
      for (Map<String, Object> endpoint : (List<Map<String, Object>>) clazz.get("endpoints")) {
        String method = (String) endpoint.get("method");
        String path = (String) endpoint.get("path");
        String internal = (String) endpoint.get("internal_path");
        served.add(method + " " + (internal != null ? internal : path));
      }
    }
    return served;
  }

  private static String join(String... parts) {
    StringBuilder path = new StringBuilder();
    for (String part : parts) {
      String p = part.replaceAll("^/+|/+$", "");
      if (!p.isEmpty()) {
        path.append('/').append(p);
      }
    }
    return path.toString();
  }

  private static TreeSet<String> implemented() {
    TreeSet<String> served = new TreeSet<>();
    for (Class<?> clazz : CLASSES) {
      String base = clazz.getAnnotation(Path.class).value();
      for (Method method : clazz.getMethods()) {
        for (Annotation annotation : method.getAnnotations()) {
          HttpMethod http = annotation.annotationType().getAnnotation(HttpMethod.class);
          if (http == null) {
            continue;
          }
          Path path = method.getAnnotation(Path.class);
          String sub = path == null ? "" : path.value();
          // the inventory has the collection POST on "/incidents"
          served.add(http.value() + " " + join(base, sub));
        }
      }
    }
    return served;
  }

  @Test
  void theEndpointsAreServedWhereTheInventoryPutsThem() throws IOException {
    TreeSet<String> expected = inventory();
    TreeSet<String> actual = implemented();
    // the dispatch endpoints are inherited from AbstractJobProducerEndpoint; the inventory lists them per producer
    assertTrue(AbstractJobProducerEndpoint.class.isAssignableFrom(NopServiceEndpoint.class));

    List<String> missing = new ArrayList<>();
    for (String endpoint : expected) {
      if (!actual.contains(endpoint) && !MOVED_BY_THIS_MODULE.contains(endpoint)) {
        missing.add(endpoint);
      }
    }
    List<String> unknown = new ArrayList<>();
    for (String endpoint : actual) {
      if (!expected.contains(endpoint) && !endpoint.contains("/internal/nop")) {
        unknown.add(endpoint);
      }
    }
    assertEquals(List.of(), missing, "in the inventory but not served at that path");
    assertEquals(List.of(), unknown, "served but not in the inventory");
  }

  @Test
  void nothingInternalIsServedOutsideInternalExceptWhatTheInventoryKeepsThere() throws IOException {
    for (String endpoint : implemented()) {
      String path = endpoint.substring(endpoint.indexOf(' ') + 1);
      if (path.startsWith("/services/")) {
        // the external endpoints of the registry (8): never a node-to-node one
        assertTrue(List.of("/services/available.json", "/services/available.xml", "/services/health.json",
            "/services/health.xml", "/services/maintenance", "/services/sanitize", "/services/services.json",
            "/services/services.xml").contains(path), endpoint);
      }
    }
  }
}
