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

package org.opencastproject.distribution.download;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.distribution.download.endpoint.DownloadDistributionRestService;
import org.opencastproject.rest.AbstractJobProducerEndpoint;
import org.opencastproject.serviceregistry.ext.RegisteredService;

import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.Path;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * The endpoints of the module against the endpoint inventory ({@code contract/endpoints.yaml}, module
 * "distribution-service-download"): all six are node-to-node and served only at their {@code internal_path}.
 */
public class EndpointContractTest {

  private static final java.nio.file.Path INVENTORY = java.nio.file.Path.of("../../../contract/endpoints.yaml");

  @SuppressWarnings("unchecked")
  private static TreeSet<String> inventory() throws Exception {
    Map<String, Object> yaml = new Yaml().load(Files.readString(INVENTORY));
    TreeSet<String> served = new TreeSet<>();
    for (Map<String, Object> clazz : (List<Map<String, Object>>) yaml.get("classes")) {
      if (!"distribution-service-download".equals(clazz.get("module"))) {
        continue;
      }
      assertEquals("/distribution/download", clazz.get("service_path"));
      assertEquals("org.opencastproject.distribution.download", clazz.get("service_type"));
      for (Map<String, Object> endpoint : (List<Map<String, Object>>) clazz.get("endpoints")) {
        assertEquals("internal", endpoint.get("classification"));
        served.add(endpoint.get("method") + " " + endpoint.get("internal_path"));
      }
    }
    return served;
  }

  private static String join(String base, String sub) {
    String path = (base + "/" + sub).replaceAll("/+", "/");
    return path.length() > 1 && path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
  }

  @Test
  void theEndpointsAreServedAtTheInternalPathsOfTheInventoryAndNowhereElse() throws Exception {
    TreeSet<String> actual = new TreeSet<>();
    String base = DownloadDistributionRestService.class.getAnnotation(Path.class).value();
    for (Method method : DownloadDistributionRestService.class.getMethods()) {
      for (Annotation annotation : method.getAnnotations()) {
        HttpMethod http = annotation.annotationType().getAnnotation(HttpMethod.class);
        if (http == null) {
          continue;
        }
        Path path = method.getAnnotation(Path.class);
        actual.add(http.value() + " " + join(base, path == null ? "" : path.value()));
      }
    }
    assertEquals(inventory(), actual);
    assertEquals(6, actual.size());
    assertTrue(AbstractJobProducerEndpoint.class.isAssignableFrom(DownloadDistributionRestService.class));
  }

  @Test
  void theRegistrationIsTheOneOfTheOldService() {
    RegisteredService registration = DownloadDistributionRestService.class.getAnnotation(RegisteredService.class);
    assertEquals("org.opencastproject.distribution.download", registration.type());
    assertEquals("/distribution/download", registration.path());
    assertTrue(registration.jobProducer());
    assertEquals(DownloadDistributionServiceImpl.JOB_TYPE, registration.type());
  }
}
