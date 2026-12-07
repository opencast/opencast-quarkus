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

package org.opencastproject.workingfilerepository.impl;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.file.Path;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

/**
 * Endpoint level tests: multipart upload, ranged / conditional / HEAD downloads on the external {@code /files} path,
 * writes only on {@code /internal/files} (which needs the node role), and the alias behaviour.
 */
@QuarkusTest
class WorkingFileRepositoryEndpointsTest {

  private static final String EXT = "/files";
  private static final String INT = "/internal/files";

  @AfterAll
  static void cleanUp() {
    FileUtils.deleteQuietly(Path.of("target/wfr-endpoint-test").toFile());
  }

  private static byte[] gif() throws Exception {
    try (InputStream in = WorkingFileRepositoryEndpointsTest.class.getResourceAsStream("/opencast_header.gif")) {
      return IOUtils.toByteArray(in);
    }
  }

  private static String upload(String field, String mp, String el, String name) throws Exception {
    return given().multiPart(field, name, gif(), "image/gif")
        .when().post(INT + "/mediapackage/" + mp + "/" + el)
        .then().statusCode(200).extract().asString();
  }

  @Test
  @TestSecurity(user = "peer", roles = "node")
  void multipartUploadReturnsUrlAndStoresBytes() throws Exception {
    String url = upload("file", "mp-up", "el1", "opencast_header.gif");
    org.junit.jupiter.api.Assertions.assertEquals(
        "http://localhost:8081/files/mediapackage/mp-up/el1/opencast_header.gif", url);
    byte[] got = given().when().get(EXT + "/mediapackage/mp-up/el1/opencast_header.gif")
        .then().statusCode(200).header("Content-Type", startsWith("image/gif")).extract().asByteArray();
    org.junit.jupiter.api.Assertions.assertArrayEquals(gif(), got);
  }

  @Test
  @TestSecurity(user = "peer", roles = "node")
  void uploadAcceptsAnyFileFieldName() throws Exception {
    // the former streaming parser took the first file part whatever its form field name was
    upload("whatever", "mp-name", "el1", "a.gif");
    given().when().get(EXT + "/mediapackage/mp-name/el1/a.gif").then().statusCode(200);
  }

  @Test
  @TestSecurity(user = "peer", roles = "node")
  void nonMultipartUploadIsBadRequest() {
    given().contentType(ContentType.TEXT).body("plain")
        .when().post(INT + "/mediapackage/mp-bad/el1").then().statusCode(400);
  }

  @Test
  @TestSecurity(user = "peer", roles = "node")
  void urlEncodedPut() {
    given().contentType(ContentType.URLENC).formParam("content", "hello ä")
        .when().post(INT + "/mediapackage/mp-form/el1/note.txt").then().statusCode(200);
    given().when().get(EXT + "/mediapackage/mp-form/el1/note.txt").then().statusCode(200).body(equalTo("hello ä"));
  }

  @Test
  @TestSecurity(user = "peer", roles = "node")
  void rangedGet() throws Exception {
    upload("file", "mp-range", "el1", "opencast_header.gif");
    int len = gif().length;
    given().header("Range", "bytes=0-9")
        .when().get(EXT + "/mediapackage/mp-range/el1/opencast_header.gif")
        .then().statusCode(206)
        .header("Content-Range", "bytes 0-9/" + len)
        .header("Content-Length", "10");
    given().header("Range", "bytes=10-")
        .when().get(EXT + "/mediapackage/mp-range/el1/opencast_header.gif")
        .then().statusCode(206)
        .header("Content-Range", "bytes 10-" + (len - 1) + "/" + len);
  }

  @Test
  @TestSecurity(user = "peer", roles = "node")
  void conditionalGetAndHead() throws Exception {
    upload("file", "mp-cond", "el1", "opencast_header.gif");
    String url = EXT + "/mediapackage/mp-cond/el1/opencast_header.gif";
    Response first = given().when().get(url).then().statusCode(200).extract().response();
    String etag = first.getHeader("ETag");
    org.junit.jupiter.api.Assertions.assertNotNull(etag);
    String md5 = etag.replace("\"", "");
    given().header("If-None-Match", md5).when().get(url).then().statusCode(304);

    given().when().head(url).then().statusCode(200)
        .header("Content-Length", String.valueOf(gif().length)).header("ETag", equalTo(etag))
        .body(equalTo(""));
    given().when().head(EXT + "/mediapackage/mp-cond/el1").then().statusCode(200)
        .header("Content-Type", startsWith("image/gif"));
    given().when().head(EXT + "/mediapackage/mp-cond/nope").then().statusCode(404);
  }

  @Test
  @TestSecurity(user = "peer", roles = "node")
  void deleteElement() throws Exception {
    upload("file", "mp-del", "el1", "opencast_header.gif");
    given().when().delete(INT + "/mediapackage/mp-del/el1").then().statusCode(200);
    given().when().get(EXT + "/mediapackage/mp-del/el1").then().statusCode(404);
    given().when().delete(INT + "/mediapackage/mp-del/el1").then().statusCode(404);
  }

  @Test
  @TestSecurity(user = "peer", roles = "node")
  void collectionLifecycle() throws Exception {
    given().multiPart("file", "c.gif", gif(), "image/gif")
        .when().post(INT + "/collection/col1").then().statusCode(200)
        .body(equalTo("http://localhost:8081/files/collection/col1/c.gif"));
    given().when().get(EXT + "/list/col1.json").then().statusCode(200).contentType(ContentType.JSON)
        .body("[0]", equalTo("http://localhost:8081/files/collection/col1/c.gif"));
    given().when().get(EXT + "/collection/col1/c.gif").then().statusCode(200);
    given().when().delete(INT + "/collection/col1/c.gif").then().statusCode(204);
    given().when().delete(INT + "/collection/col1/c.gif").then().statusCode(404);
  }

  @Test
  @TestSecurity(user = "peer", roles = "node")
  void copyMoveAndUris() throws Exception {
    given().multiPart("file", "m.gif", gif(), "image/gif").when().post(INT + "/collection/col2").then().statusCode(200);
    given().when().post(INT + "/copy/col2/m.gif/mp-copy/el1/copy.gif").then().statusCode(200)
        .body(equalTo("http://localhost:8081/files/mediapackage/mp-copy/el1/copy.gif"));
    given().when().post(INT + "/move/col2/m.gif/mp-move/el1/moved.gif").then().statusCode(200);
    given().when().get(EXT + "/mediapackage/mp-move/el1/moved.gif").then().statusCode(200);
    given().when().get(EXT + "/collection/col2/m.gif").then().statusCode(404);
    given().when().get(EXT + "/uri/mp-copy/el1").then().statusCode(200)
        .body(equalTo("http://localhost:8081/files/mediapackage/mp-copy/el1/copy.gif"));
    given().when().get(EXT + "/baseUri").then().statusCode(200).body(equalTo("http://localhost:8081/files"));
    given().when().get(EXT + "/storage").then().statusCode(200).body(containsString("\"size\""));
  }

  // --- the endpoint split (ADR-0006) -------------------------------------------------------------------------------

  @Test
  @TestSecurity(user = "peer", roles = "node")
  void writesAreNotServedOnTheExternalPath() throws Exception {
    given().multiPart("file", "x.gif", gif(), "image/gif")
        .when().post(EXT + "/mediapackage/mp-ext/el1").then().statusCode(405);
    given().when().delete(EXT + "/mediapackage/mp-ext/el1").then().statusCode(405);
    given().multiPart("file", "x.gif", gif(), "image/gif")
        .when().post(EXT + "/collection/col9").then().statusCode(anyOf(equalTo(404), equalTo(405)));
  }

  @Test
  void internalAliasNeedsTheNodeRole() {
    given().when().get(INT + "/baseUri").then().statusCode(401);
    given().multiPart("file", "x.gif", new byte[] {1}, "image/gif")
        .when().post(INT + "/collection/col9").then().statusCode(401);
    given().when().delete(INT + "/mediapackage/mp/el").then().statusCode(401);
  }

  @Test
  void externalReadsAreOpen() {
    given().when().get(EXT + "/baseUri").then().statusCode(200);
    given().when().get(EXT + "/mediapackage/none/none").then().statusCode(404)
        .body(equalTo("The resource you requested does not exist."));
    // the corpus scenario misc-small-services probes these
    given().when().get(EXT + "/list/nope.json").then().statusCode(404);
    given().when().get(EXT + "/collection/c/f.txt").then().statusCode(404);
    given().when().get(EXT + "/uri/mp/el/name.mp4").then().statusCode(200)
        .body(equalTo("http://localhost:8081/files/mediapackage/mp/el/name.mp4"));
  }

  @Test
  @TestSecurity(user = "peer", roles = "node")
  void internalAliasServesReads() throws Exception {
    upload("file", "mp-alias", "el1", "opencast_header.gif");
    given().when().get(INT + "/mediapackage/mp-alias/el1/opencast_header.gif").then().statusCode(200)
        .header("Content-Type", not(equalTo("")));
    given().when().get(INT + "/baseUri").then().statusCode(200).body(equalTo("http://localhost:8081/files"));
  }
}
