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

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.opencastproject.job.api.Incident;
import org.opencastproject.job.api.JaxbJob;
import org.opencastproject.job.api.Job;
import org.opencastproject.job.api.JobParser;
import org.opencastproject.persistence.DBSessionFactory;
import org.opencastproject.serviceregistry.api.IncidentService;
import org.opencastproject.serviceregistry.api.ServiceRegistry;
import org.opencastproject.serviceregistry.impl.RegistryFixture;
import org.opencastproject.util.DateTimeSupport;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.List;
import java.util.Map;

/** The incident endpoints, backed by the incident service of the application (texts from the class path). */
@QuarkusTest
public class IncidentServiceEndpointTest {

  @Inject
  DBSessionFactory sessions;

  @Inject
  ServiceRegistry registry;

  @Inject
  IncidentService incidentService;

  private Job job;

  @BeforeEach
  void setUp() throws Exception {
    RegistryFixture.clean(sessions);
    String host = registry.getRegistryHostname();
    registry.registerHost(host, "127.0.0.1", "node", 1024, 4, 4f);
    registry.registerService("org.opencastproject.incidenttest", host, "/incidenttest");
    job = registry.createJob("org.opencastproject.incidenttest", "op");
  }

  @Test
  void incidentsArePostedAndRetrieved() throws Exception {
    var post = given().contentType(ContentType.URLENC).formParam("job", JobParser.toXml(new JaxbJob(job)))
        .formParam("date", DateTimeSupport.toUTC(new Date().getTime())).formParam("code", "org.test.1")
        .formParam("severity", "FAILURE").formParam("params", "name=value")
        .formParam("details", "[{\"title\":\"t\",\"content\":\"c\"}]").post("/incidents");
    post.then().statusCode(201).body("incident.severity", equalTo("FAILURE"))
        .body("incident.code", equalTo("org.test.1"));
    String location = post.header("Location");
    assertEquals(true, location.endsWith(".xml"), location);
    long id = Long.parseLong(post.path("incident.id"));

    given().get("/incidents/" + id + ".json").then().statusCode(200).body("incident.code", equalTo("org.test.1"))
        .body("incident.severity", equalTo("FAILURE"));
    given().get("/incidents/" + id + ".xml").then().statusCode(200).body("incident.code", equalTo("org.test.1"));
    given().get("/incidents/987654.json").then().statusCode(404);

    given().queryParam("id", job.getId()).get("/incidents/job/incidents.json").then().statusCode(200)
        .body("incidentList.incident.code", hasItem("org.test.1"));
    given().get("/incidents/job/" + job.getId() + ".json").then().statusCode(200)
        .body("incidentTree.incident.code", hasItem("org.test.1"));
    given().queryParam("format", "full").get("/incidents/job/" + job.getId() + ".xml").then().statusCode(200);
    given().queryParam("cascade", "true").get("/incidents/job/" + job.getId() + ".json").then().statusCode(200);

    List<Incident> stored = incidentService.getIncidentsOfJob(List.of(job.getId()));
    assertEquals(1, stored.size());
    assertEquals(Map.of("name", "value"), stored.get(0).getDescriptionParameters());
    assertEquals("t", stored.get(0).getDetails().get(0).getA());
  }

  @Test
  void aMissingJobIsAConflictAndBadInputIsRejected() throws Exception {
    given().contentType(ContentType.URLENC).formParam("job", "<job xmlns=\"http://job.opencastproject.org\" id=\"42\"/>")
        .formParam("date", DateTimeSupport.toUTC(new Date().getTime())).formParam("code", "x")
        .formParam("severity", "INFO").post("/incidents").then().statusCode(409);
    given().contentType(ContentType.URLENC).formParam("job", "nonsense").post("/incidents").then().statusCode(400);
  }

  @Test
  void textsFromTheClassPathAreLocalized() throws Exception {
    var post = given().contentType(ContentType.URLENC).formParam("job", JobParser.toXml(new JaxbJob(job)))
        .formParam("date", DateTimeSupport.toUTC(new Date().getTime())).formParam("code", "org.opencastproject.test.7")
        .formParam("severity", "INFO").formParam("params", "what=things").post("/incidents");
    long id = Long.parseLong(post.path("incident.id"));
    // incident-l10n/org.opencastproject.test.properties (and the _de variant) of the test resources
    given().queryParam("locale", "en").get("/incidents/localization/" + id).then().statusCode(200).body("title", equalTo("Test incident"))
        .body("description", containsString("things"));
    given().queryParam("locale", "de").get("/incidents/localization/" + id).then().statusCode(200)
        .body("title", equalTo("Testvorfall"));
  }
}
