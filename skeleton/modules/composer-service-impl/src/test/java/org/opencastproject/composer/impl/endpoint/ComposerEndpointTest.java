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

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.opencastproject.composer.api.ComposerService;
import org.opencastproject.content.ContentSources;
import org.opencastproject.job.api.Job;
import org.opencastproject.serviceregistry.api.ServiceRegistry;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Map;

/**
 * The composer endpoint on the Quarkus test application (the old module had no test for this path): the encoding profiles
 * come in through the {@code encoding} content type, the endpoint is served below {@code /internal} only, and a job that
 * the dispatcher posts to {@code /internal/composer/ffmpeg/dispatch} is accepted and run by the composer service.
 */
@QuarkusTest
@WithTestResource(ComposerEndpointTest.Content.class)
class ComposerEndpointTest {

  static final String BASE = "/internal/composer/ffmpeg";

  /** {@code <root>/encoding} with the profiles that Opencast ships. */
  public static class Content implements QuarkusTestResourceLifecycleManager {
    @Override
    public Map<String, String> start() {
      Path root = Path.of("target", "composer-content").toAbsolutePath();
      try (InputStream in = ComposerEndpointTest.class.getResourceAsStream("/shipped/encoding/opencast.properties")) {
        Files.createDirectories(root.resolve("encoding"));
        Files.copy(in, root.resolve("encoding/opencast.properties"), StandardCopyOption.REPLACE_EXISTING);
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
      return Map.of("opencast.content.root", root.toString());
    }

    @Override
    public void stop() {
    }
  }

  @Inject
  ContentSources sources;

  @Inject
  ServiceRegistry registry;

  private static String resource(String name) throws IOException {
    try (InputStream in = ComposerEndpointTest.class.getResourceAsStream(name)) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  private static Path contentDir() {
    return Path.of("target", "composer-content", "encoding").toAbsolutePath();
  }

  @Test
  void profilesLoadedFromContentAreListedAndServedWhileTheOldPathIsGone() {
    given().when().get(BASE + "/profiles.xml").then().statusCode(200)
        .body(containsString("mp4-preview.http"), containsString("player-preview.http"));
    given().when().get(BASE + "/profile/mp4-preview.http.xml").then().statusCode(200)
        .body(containsString("mp4-preview.http"));
    given().when().get(BASE + "/profile/does-not-exist.xml").then().statusCode(404);
    // node-to-node only: the pre-/internal path is not served
    given().when().get("/composer/ffmpeg/profiles.xml").then().statusCode(404);
  }

  @Test
  void profilesFollowTheContentChangesAddedChangedRemoved() throws Exception {
    Path extra = contentDir().resolve("extra.properties");
    String profile = "profile.extra.work.name = extra\n" + "profile.extra.work.input = visual\n"
        + "profile.extra.work.output = visual\n" + "profile.extra.work.suffix = -extra.mp4\n"
        + "profile.extra.work.jobload = 3.5\n" + "profile.extra.work.ffmpeg.command = -i #{in.video.path} #{out.dir}/#{out.name}#{out.suffix}\n";
    try {
      Files.writeString(extra, profile);
      assertEquals(1, sources.refresh("encoding"));
      given().get(BASE + "/profile/extra.work.xml").then().statusCode(200).body(containsString("extra"));

      Files.writeString(extra, profile.replace("= extra\n", "= extra, edited\n"));
      Files.setLastModifiedTime(extra, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 5000));
      assertEquals(1, sources.refresh("encoding"));
      given().get(BASE + "/profile/extra.work.xml").then().statusCode(200).body(containsString("extra, edited"));

      // a broken file does not disturb the others
      Files.writeString(contentDir().resolve("broken.properties"), "profile.b.name = broken\n");
      sources.refresh("encoding");
      given().get(BASE + "/profiles.xml").then().statusCode(200).body(containsString("mp4-preview.http"));
      given().get(BASE + "/profile/b.xml").then().statusCode(404);
    } finally {
      Files.deleteIfExists(extra);
      Files.deleteIfExists(contentDir().resolve("broken.properties"));
    }
    sources.refresh("encoding");
    given().get(BASE + "/profile/extra.work.xml").then().statusCode(404);
    given().get(BASE + "/profile/mp4-preview.http.xml").then().statusCode(200);
  }

  @Test
  void aDispatchedJobIsAcceptedAndRunByTheComposer() throws Exception {
    given().when().head(BASE + "/dispatch").then().statusCode(200);

    // the job is created through the endpoint like the remote proxy does
    String jobXml = given().formParam("sourceTrack", resource("/composer_test_source_track_video.xml"))
        .formParam("profileId", "mp4-preview.http").post(BASE + "/encode")
        .then().statusCode(200).body(containsString("<job"), containsString(ComposerService.JOB_TYPE))
        .extract().asString();
    long id = Long.parseLong(jobXml.replaceAll("(?s).*<job[^>]* id=\"(\\d+)\".*", "$1"));
    assertEquals("Encode", registry.getJob(id).getOperation());

    // a job of the dispatching node: running state is up to the composer, the registry does not dispatch it again
    Job queued = registry.createJob(ComposerService.JOB_TYPE, "Encode",
        java.util.List.of("mp4-preview.http", resource("/composer_test_source_track_video.xml")), null, false, 1.0f);
    id = queued.getId();

    // an unknown job is refused
    given().formParam("id", 987654321L).formParam("operation", "Encode").post(BASE + "/dispatch")
        .then().statusCode(404);

    // the dispatcher of another node hands the job over: accepted, run (the workspace has no file: it fails)
    given().formParam("id", id).formParam("operation", "Encode").post(BASE + "/dispatch")
        .then().statusCode(204);
    long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
    while (registry.getJob(id).getStatus() != Job.Status.FAILED && System.nanoTime() < deadline) {
      Thread.sleep(50);
    }
    assertEquals(Job.Status.FAILED, registry.getJob(id).getStatus());
  }
}
