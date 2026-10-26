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

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.distribution.api.DownloadDistributionService;
import org.opencastproject.job.api.JobProducer;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

import jakarta.inject.Inject;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The module as a CDI application with the real configuration and JAX-RS: wiring, the shipped URL default, and the
 * node-to-node endpoints (below /internal; gone from the old paths).
 */
@QuarkusTest
public class DownloadDistributionQuarkusTest {

  @Inject
  DownloadDistributionService service;

  private String mediaPackage() throws Exception {
    return IOUtils.toString(getClass().getResourceAsStream("/mediapackage.xml"), StandardCharsets.UTF_8);
  }

  @Test
  void theServiceIsTheLocalJobProducerOfTheDownloadType() {
    assertTrue(service instanceof JobProducer);
    assertEquals("org.opencastproject.distribution.download", ((JobProducer) service).getJobType());
  }

  @Test
  void distributeAndRetractSynchronouslyThroughTheInternalEndpoints() throws Exception {
    String xml = given().contentType(ContentType.URLENC).formParam("mediapackage", mediaPackage())
        .formParam("channelId", "engage-player").formParam("elementId", "[\"track-1\"]")
        .formParam("checkAvailability", "false").post("/internal/distribution/download/distributesync").then()
        .statusCode(200).extract().asString();
    // the URL base is the shipped default (server URL + /static)
    assertTrue(xml.contains("http://localhost:8080/static/mh_default_org/engage-player/10.0000/1/track-1/media.mov"),
        xml);
    Path file = Path.of("target/quarkus-downloads/mh_default_org/engage-player/10.0000/1/track-1/media.mov");
    assertTrue(Files.isRegularFile(file));

    given().contentType(ContentType.URLENC).formParam("mediapackage", mediaPackage())
        .formParam("channelId", "engage-player").formParam("elementId", "[\"track-1\"]")
        .post("/internal/distribution/download/retractsync").then().statusCode(200);
    assertTrue(Files.notExists(file));
  }

  @Test
  void theDispatchHeartbeatIsInternalAndTheOldPathsAreGone() {
    given().head("/internal/distribution/download/dispatch").then().statusCode(200);
    given().head("/distribution/download/dispatch").then().statusCode(404);
    given().contentType(ContentType.URLENC).formParam("elementId", "[]")
        .post("/distribution/download/distributesync").then().statusCode(404);
  }

  @Test
  void anUnknownElementIsAServerError() throws Exception {
    given().contentType(ContentType.URLENC).formParam("mediapackage", mediaPackage())
        .formParam("channelId", "engage-player").formParam("elementId", "[\"nope\"]")
        .post("/internal/distribution/download/distributesync").then().statusCode(500)
        .body(containsString(""));
  }
}
