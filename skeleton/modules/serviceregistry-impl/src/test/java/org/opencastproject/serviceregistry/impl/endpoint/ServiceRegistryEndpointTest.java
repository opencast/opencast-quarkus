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
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.job.api.JaxbJob;
import org.opencastproject.job.api.Job;
import org.opencastproject.job.api.JobParser;
import org.opencastproject.persistence.DBSessionFactory;
import org.opencastproject.serviceregistry.api.ServiceRegistry;
import org.opencastproject.serviceregistry.impl.RegistryFixture;
import org.opencastproject.serviceregistry.impl.ServiceRegistrar;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The REST API of the registry: the external endpoints stay on {@code /services}, the endpoints the nodes call are
 * below {@code /internal/services} (ADR-0006) and gone from the old path.
 */
@QuarkusTest
public class ServiceRegistryEndpointTest {

  private static final String NOP = "org.opencastproject.nop";

  @Inject
  DBSessionFactory sessions;

  @Inject
  ServiceRegistry registry;

  @Inject
  ServiceRegistrar registrar;

  private String host;

  @BeforeEach
  void setUp() throws Exception {
    RegistryFixture.clean(sessions);
    host = registry.getRegistryHostname();
    registry.registerHost(host, "127.0.0.1", "node", 1024, 4, 4f);
    registrar.registerAll(registrar.discover());
  }

  // ---- external endpoints

  @Test
  void servicesAsJsonHaveTheFormatOfTheOldStack() {
    given().get("/services/services.json").then().statusCode(200).contentType(containsString("application/json"))
        .body("services.service.type", hasItems(NOP, "org.opencastproject.serviceregistry",
            "org.opencastproject.incident"))
        .body("services.service.find { it.type == '" + NOP + "' }.path", equalTo("/nop"))
        .body("services.service.find { it.type == '" + NOP + "' }.jobproducer", equalTo(true))
        .body("services.service.find { it.type == '" + NOP + "' }.service_state", equalTo("NORMAL"))
        .body("services.service.find { it.type == '" + NOP + "' }.host", equalTo(host));
  }

  @Test
  void servicesAsXmlHaveTheFormatOfTheOldStack() {
    given().get("/services/services.xml").then().statusCode(200).contentType(containsString("xml"))
        .body("services.service.type", hasItem(NOP))
        .body("services.service.find { it.type == '" + NOP + "' }.jobproducer", equalTo("true"));
    // the namespace of the registry's XML
    assertTrue(given().get("/services/services.xml").asString()
        .contains("xmlns=\"http://serviceregistry.opencastproject.org\""));
  }

  @Test
  void servicesCanBeFilteredAndAMissingServiceIsA404() {
    given().queryParam("serviceType", NOP).queryParam("host", host).get("/services/services.json").then()
        .statusCode(200).body("services.service.size()", equalTo(1));
    given().queryParam("serviceType", NOP).get("/services/services.json").then().statusCode(200)
        .body("services.service.type", hasItem(NOP)).body("services.service.type", not(hasItem("x")));
    given().queryParam("host", host).get("/services/services.xml").then().statusCode(200);
    given().queryParam("serviceType", "no.such.type").queryParam("host", host).get("/services/services.json").then()
        .statusCode(404);
  }

  @Test
  void healthCountsTheServiceStates() {
    given().get("/services/health.json").then().statusCode(200).body("health.healthy", equalTo(4))
        .body("health.warning", equalTo(0)).body("health.error", equalTo(0));
    given().get("/services/health.xml").then().statusCode(200).body("health.healthy", equalTo("4"));
    given().queryParam("serviceType", NOP).queryParam("host", host).get("/services/health.json").then()
        .statusCode(200).body("health.healthy", equalTo(1));
    given().queryParam("serviceType", "no.such.type").queryParam("host", host).get("/services/health.json").then()
        .statusCode(404);
  }

  @Test
  void availableServicesNeedAServiceType() {
    given().get("/services/available.json").then().statusCode(400).body(equalTo("Service type must be specified"));
    given().queryParam("serviceType", NOP).get("/services/available.json").then().statusCode(200)
        .body("services.service.type", hasItem(NOP));
    given().queryParam("serviceType", NOP).get("/services/available.xml").then().statusCode(200)
        .body("services.service.type", equalTo(NOP));
  }

  @Test
  void maintenanceModeAndSanitize() throws Exception {
    given().contentType(ContentType.URLENC).formParam("host", host).formParam("maintenance", "true")
        .post("/services/maintenance").then().statusCode(204);
    assertTrue(registry.getHostRegistration(host).isMaintenanceMode());
    given().contentType(ContentType.URLENC).formParam("host", host).formParam("maintenance", "false")
        .post("/services/maintenance").then().statusCode(204);
    assertFalse(registry.getHostRegistration(host).isMaintenanceMode());
    given().contentType(ContentType.URLENC).formParam("host", "http://no-such-host:1").formParam("maintenance", "true")
        .post("/services/maintenance").then().statusCode(404);

    given().contentType(ContentType.URLENC).formParam("serviceType", NOP).formParam("host", host)
        .post("/services/sanitize").then().statusCode(204);
    given().contentType(ContentType.URLENC).formParam("serviceType", "org.opencastproject.nothing")
        .formParam("host", "http://no-such-host:1").post("/services/sanitize").then().statusCode(404);
  }

  // ---- node-to-node endpoints below /internal

  @ParameterizedTest
  @ValueSource(strings = {"hosts.json", "hosts.xml", "statistics.json", "statistics.xml", "activeJobs.json",
      "activeJobs.xml", "jobs.xml", "count", "currentload", "maxload", "ownload"})
  void internalEndpointsAreBelowInternalOnly(String path) {
    given().get("/internal/services/" + path).then().statusCode(200);
    given().get("/services/" + path).then().statusCode(404);
  }

  @Test
  void hostsAndLoads() {
    given().get("/internal/services/hosts.json").then().statusCode(200)
        .body("hosts.host.base_url", hasItem(host)).body("hosts.host[0].max_load", equalTo(4.0f))
        .body("hosts.host[0].cores", equalTo(4));
    given().get("/internal/services/maxload").then().statusCode(200).body("load.nodes.node.@host", equalTo(host))
        .body("load.nodes.node.@maxLoad", equalTo("4.0"));
    given().queryParam("host", host).get("/internal/services/maxload").then().statusCode(200);
    given().queryParam("host", "http://unknown:1").get("/internal/services/maxload").then().statusCode(404);
    given().get("/internal/services/currentload").then().statusCode(200).body("load.nodes.node.@currentLoad",
        equalTo("0.0"));
    given().get("/internal/services/ownload").then().statusCode(200).body(equalTo("0.0"));
    given().redirects().follow(false).get("/internal/services/maxconcurrentjobs").then().statusCode(301)
        .header("Location", equalTo("/internal/services/maxload"));
  }

  @Test
  void hostsAndServicesAreRegisteredThroughTheApi() throws Exception {
    String node = "http://127.0.0.9:8080";
    given().contentType(ContentType.URLENC).formParam("host", node).formParam("address", "127.0.0.9")
        .formParam("nodeName", "nine").formParam("memory", 2048).formParam("cores", 2).formParam("maxLoad", 2.5f)
        .post("/internal/services/registerhost").then().statusCode(204);
    assertEquals(2.5f, registry.getHostRegistration(node).getMaxLoad());

    given().contentType(ContentType.URLENC).formParam("serviceType", "org.opencastproject.apitest")
        .formParam("host", node).formParam("path", "/apitest").formParam("jobProducer", true)
        .post("/internal/services/register").then().statusCode(200).body("service.path", equalTo("/apitest"))
        .body("service.jobproducer", equalTo("true"));
    assertTrue(registry.getServiceRegistration("org.opencastproject.apitest", node).isJobProducer());

    given().contentType(ContentType.URLENC).formParam("host", node).post("/internal/services/disablehost").then()
        .statusCode(204);
    assertFalse(registry.getHostRegistration(node).isActive());
    given().contentType(ContentType.URLENC).formParam("host", node).post("/internal/services/enablehost").then()
        .statusCode(204);
    assertTrue(registry.getHostRegistration(node).isActive());
    given().contentType(ContentType.URLENC).formParam("host", "http://unknown:1")
        .post("/internal/services/enablehost").then().statusCode(404);

    given().contentType(ContentType.URLENC).formParam("serviceType", "org.opencastproject.apitest")
        .formParam("host", node).post("/internal/services/unregister").then().statusCode(204);
    assertFalse(registry.getServiceRegistration("org.opencastproject.apitest", node).isOnline());

    given().contentType(ContentType.URLENC).formParam("host", node).post("/internal/services/unregisterhost").then()
        .statusCode(204);
    assertFalse(registry.getHostRegistration(node).isOnline());
    given().contentType(ContentType.URLENC).formParam("host", "http://unknown:1")
        .post("/internal/services/unregisterhost").then().statusCode(404);
  }

  @Test
  void jobLifecycleThroughTheApi() throws Exception {
    var created = given().contentType(ContentType.URLENC).formParam("jobType", NOP).formParam("host", host)
        .formParam("operation", "op").formParam("arg", "a").formParam("arg", "b").formParam("jobLoad", "2.5")
        .formParam("start", "false").post("/internal/services/job");
    // the old endpoint answers the creation in XML
    created.then().statusCode(201).body("job.operation", equalTo("op")).body("job.@type", equalTo(NOP))
        .body("job.args.arg[0]", equalTo("a")).body("job.args.arg[1]", equalTo("b")).body("job.jobLoad", equalTo("2.5"))
        .body("job.url", containsString("/internal/services/job/"));
    long id = Long.parseLong(created.path("job.@id"));

    given().get("/internal/services/job/" + id + ".json").then().statusCode(200).body("job.id", equalTo((int) id));
    given().get("/internal/services/job/" + id + ".xml").then().statusCode(200).body("job.operation", equalTo("op"));
    given().get("/internal/services/job/987654.json").then().statusCode(404);
    given().queryParam("serviceType", NOP).get("/internal/services/jobs.xml").then().statusCode(200)
        .body("jobs.job.size()", equalTo(1));
    given().queryParam("serviceType", NOP).get("/internal/services/count").then().statusCode(200).body(equalTo("1"));
    given().queryParam("serviceType", NOP).queryParam("status", "INSTANTIATED").queryParam("host", host)
        .get("/internal/services/count").then().statusCode(200).body(equalTo("1"));
    given().queryParam("host", host).queryParam("status", "INSTANTIATED").get("/internal/services/count").then()
        .statusCode(500); // the service type is required together with the host

    // a child job
    var child = given().contentType(ContentType.URLENC).formParam("jobType", NOP).formParam("host", host)
        .formParam("operation", "child").formParam("start", "false").post("/internal/services/job");
    assertEquals(201, child.statusCode());
    given().get("/internal/services/job/" + id + "/children.json").then().statusCode(200);

    // update: the client sends the job as XML
    Job job = registry.getJob(id);
    job.setStatus(Job.Status.RUNNING);
    job.setPayload("payload");
    given().contentType(ContentType.URLENC).formParam("job", JobParser.toXml(new JaxbJob(job)))
        .put("/internal/services/job/" + id + ".xml").then().statusCode(204);
    assertEquals(Job.Status.RUNNING, registry.getJob(id).getStatus());
    assertEquals("payload", registry.getJob(id).getPayload());
    given().get("/internal/services/activeJobs.json").then().statusCode(200).body("jobs.job.id", hasItem((int) id));

    given().delete("/internal/services/job/" + id).then().statusCode(204);
    given().delete("/internal/services/job/" + id).then().statusCode(404);
  }

  @Test
  void jobsCanBeRemovedInBulk() throws Exception {
    Job a = registry.createJob(NOP, "a");
    Job b = registry.createJob(NOP, "b");
    given().contentType(ContentType.URLENC).formParam("jobIds", "[" + a.getId() + "," + b.getId() + "]")
        .post("/internal/services/removejobs").then().statusCode(204);
    assertEquals(0, registry.getJobs(NOP, null).size());
    given().contentType(ContentType.URLENC).formParam("lifetime", 1).post("/internal/services/removeparentlessjobs")
        .then().statusCode(204);
  }
}
