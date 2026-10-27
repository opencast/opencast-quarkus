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

package org.opencastproject.composer.impl.endpoint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.composer.api.ComposerService;
import org.opencastproject.rest.AbstractJobProducerEndpoint;
import org.opencastproject.serviceregistry.ext.RegisteredService;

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
 * The endpoint of this module against the endpoint inventory ({@code contract/endpoints.yaml}, module
 * "composer-ffmpeg"): all 18 endpoints are internal (the composer has no external endpoint), served only below
 * {@code /internal} where the inventory puts them, and registered under the type and path of the old service.
 */
public class EndpointContractTest {

  private static final java.nio.file.Path INVENTORY = java.nio.file.Path.of("../../../contract/endpoints.yaml");

  @SuppressWarnings("unchecked")
  private static TreeSet<String> inventory() throws IOException {
    Map<String, Object> yaml = new Yaml().load(Files.readString(INVENTORY));
    TreeSet<String> served = new TreeSet<>();
    for (Map<String, Object> clazz : (List<Map<String, Object>>) yaml.get("classes")) {
      if (!"composer-ffmpeg".equals(clazz.get("module"))) {
        continue;
      }
      assertEquals("internal", clazz.get("class_classification"));
      for (Map<String, Object> endpoint : (List<Map<String, Object>>) clazz.get("endpoints")) {
        assertEquals("internal", endpoint.get("classification"));
        served.add(endpoint.get("method") + " " + endpoint.get("internal_path"));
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
    String base = ComposerRestService.class.getAnnotation(Path.class).value();
    for (Method method : ComposerRestService.class.getMethods()) {
      for (Annotation annotation : method.getAnnotations()) {
        HttpMethod http = annotation.annotationType().getAnnotation(HttpMethod.class);
        if (http == null) {
          continue;
        }
        Path path = method.getAnnotation(Path.class);
        served.add(http.value() + " " + join(base, path == null ? "" : path.value()));
      }
    }
    return served;
  }

  @Test
  void the18EndpointsAreServedBelowInternalWhereTheInventoryPutsThem() throws IOException {
    TreeSet<String> expected = inventory();
    assertEquals(18, expected.size());
    assertTrue(AbstractJobProducerEndpoint.class.isAssignableFrom(ComposerRestService.class));
    assertEquals(expected, implemented());
  }

  @Test
  void theServiceIsRegisteredUnderItsOldTypeAndPath() {
    RegisteredService registration = ComposerRestService.class.getAnnotation(RegisteredService.class);
    assertNotNull(registration);
    assertEquals(ComposerService.JOB_TYPE, registration.type());
    assertEquals("/composer/ffmpeg", registration.path());
    assertTrue(registration.jobProducer());
    assertTrue(new ArrayList<>(implemented()).stream().allMatch(e -> e.contains(" /internal/composer/ffmpeg/")));
  }
}
