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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.composer.api.ComposerService;
import org.opencastproject.composer.api.EncoderException;
import org.opencastproject.composer.api.EncodingProfile;
import org.opencastproject.composer.api.LaidOutElement;
import org.opencastproject.composer.layout.Dimension;
import org.opencastproject.composer.layout.Layout;
import org.opencastproject.composer.layout.Offset;
import org.opencastproject.composer.remote.ComposerServiceRemoteImpl;
import org.opencastproject.job.api.Job;
import org.opencastproject.mediapackage.Attachment;
import org.opencastproject.mediapackage.MediaPackageElementParser;
import org.opencastproject.mediapackage.Track;
import org.opencastproject.security.api.TrustedHttpClient;
import org.opencastproject.security.api.TrustedHttpClientException;
import org.opencastproject.serviceregistry.api.ServiceRegistration;
import org.opencastproject.serviceregistry.api.ServiceRegistry;
import org.opencastproject.smil.api.SmilService;
import org.opencastproject.smil.entity.api.Smil;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;

import jakarta.inject.Inject;

import org.apache.http.HttpResponse;
import org.apache.http.client.HttpClient;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.impl.client.HttpClients;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The proxy of the admin node ({@code composer-service-remote}) against the real endpoint of the worker, over HTTP on the
 * test application: the form parameters and XML payloads of every operation are understood by the endpoint, the job it
 * answers with is the one the composer created, and the proxy asks for the `/internal` path of the registered service
 * path. The proxy's HTTP client is a plain one (mTLS is covered by the node-client and the two-node proof).
 */
@QuarkusTest
@WithTestResource(ComposerEndpointTest.Content.class)
class ComposerRemoteRoundTripTest {

  private static final String PROFILE = "mp4-preview.http";

  @Inject
  ServiceRegistry registry;

  @Inject
  SmilService smilService;

  private final List<String> requested = new CopyOnWriteArrayList<>();
  private ComposerServiceRemoteImpl remote;
  private Track video;
  private Track audio;
  private Attachment image;

  private static String resource(String name) throws IOException {
    try (InputStream in = ComposerRemoteRoundTripTest.class.getResourceAsStream(name)) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  @BeforeEach
  void setUp() throws Exception {
    HttpClient http = HttpClients.createDefault();
    TrustedHttpClient client = new TrustedHttpClient() {
      @Override
      public HttpResponse execute(HttpUriRequest request) throws TrustedHttpClientException {
        requested.add(request.getMethod() + " " + request.getURI().getPath());
        try {
          return http.execute(request);
        } catch (IOException e) {
          throw new TrustedHttpClientException(e);
        }
      }

      @Override
      public HttpResponse execute(HttpUriRequest request, int connectionTimeout, int socketTimeout)
          throws TrustedHttpClientException {
        return execute(request);
      }

      @Override
      public void close(HttpResponse response) throws IOException {
        if (response != null && response.getEntity() != null) {
          response.getEntity().getContent().close();
        }
      }
    };
    ServiceRegistration worker = (ServiceRegistration) Proxy.newProxyInstance(getClass().getClassLoader(),
        new Class<?>[] {ServiceRegistration.class}, (proxy, method, args) -> switch (method.getName()) {
          case "getHost" -> "http://localhost:8081";
          case "getPath" -> "/composer/ffmpeg";
          default -> throw new UnsupportedOperationException(method.getName());
        });
    ServiceRegistry nodeRegistry = (ServiceRegistry) Proxy.newProxyInstance(getClass().getClassLoader(),
        new Class<?>[] {ServiceRegistry.class}, (proxy, method, args) -> {
          if (method.getName().equals("getServiceRegistrationsByLoad")) {
            assertEquals(ComposerService.JOB_TYPE, args[0]);
            return List.of(worker);
          }
          throw new UnsupportedOperationException(method.getName());
        });
    remote = new ComposerServiceRemoteImpl();
    remote.setTrustedHttpClient(client);
    remote.setRemoteServiceManager(nodeRegistry);

    video = (Track) MediaPackageElementParser.getFromXml(resource("/composer_test_source_track_video.xml"));
    audio = (Track) MediaPackageElementParser.getFromXml(resource("/composer_test_source_track_audio.xml"));
    image = (Attachment) MediaPackageElementParser.getFromXml(resource("/composer_test_source_attachment_image.xml"));
  }

  private void assertJob(Job job, String operation, String requestedPath) {
    assertNotNull(job);
    assertEquals(ComposerService.JOB_TYPE, job.getJobType());
    assertEquals(operation, job.getOperation());
    assertEquals("POST " + requestedPath, requested.get(requested.size() - 1));
    assertTrue(requestedPath.startsWith("/internal/composer/ffmpeg/"));
  }

  @Test
  void profilesAreListedAndFetchedThroughTheInternalPath() {
    EncodingProfile[] profiles = remote.listProfiles();
    assertEquals(18, profiles.length);
    assertEquals("GET /internal/composer/ffmpeg/profiles.xml", requested.get(0));

    EncodingProfile profile = remote.getProfile(PROFILE);
    assertEquals(PROFILE, profile.getIdentifier());
    assertEquals("preview video", profile.getName());
    assertEquals("GET /internal/composer/ffmpeg/profile/" + PROFILE + ".xml", requested.get(requested.size() - 1));
  }

  @Test
  void everyJobOperationReachesTheEndpointAndCreatesItsJob() throws Exception {
    assertJob(remote.encode(video, PROFILE), "Encode", "/internal/composer/ffmpeg/encode");
    assertJob(remote.parallelEncode(video, PROFILE), "ParallelEncode", "/internal/composer/ffmpeg/parallelencode");
    assertJob(remote.multiEncode(video, List.of(PROFILE, "fast.http")), "MultiEncode",
        "/internal/composer/ffmpeg/multiencode");
    assertJob(remote.demux(video, PROFILE), "Demux", "/internal/composer/ffmpeg/demux");
    assertJob(remote.trim(video, PROFILE, 1000, 5000), "Trim", "/internal/composer/ffmpeg/trim");
    assertJob(remote.mux(video, audio, "mux-av.copy"), "Mux", "/internal/composer/ffmpeg/mux");
    assertJob(remote.mux(Map.of("video", video, "audio", audio), "mux-av.copy"), "Mux",
        "/internal/composer/ffmpeg/mux");
    assertJob(remote.image(video, "player-preview.http", 1.5, 3.0), "Image", "/internal/composer/ffmpeg/image");
    assertJob(remote.image(video, "player-preview.http", Map.of("time", "2.0")), "Image",
        "/internal/composer/ffmpeg/image");
    assertJob(remote.convertImage(image, "search-cover.http"), "ImageConversion",
        "/internal/composer/ffmpeg/convertimage");
    assertJob(remote.imageToVideo(image, "image-movie.work", 5.0), "ImageToVideo",
        "/internal/composer/ffmpeg/imagetovideo");
    assertJob(remote.concat("concat.work", new Dimension(640, 480), true, video, video), "Concat",
        "/internal/composer/ffmpeg/concat");
    assertJob(remote.concat("concat.work", new Dimension(640, 480), 25.0f, false, video, video), "Concat",
        "/internal/composer/ffmpeg/concat");
    Layout layout = new Layout(new Dimension(320, 240), new Offset(10, 20));
    assertJob(remote.composite(new Dimension(640, 480), Optional.of(new LaidOutElement<>(video, layout)),
        new LaidOutElement<>(video, layout), Optional.empty(), "composite.http", "black", "both"), "Composite",
        "/internal/composer/ffmpeg/composite");

    String smilXml = "<?xml version='1.0' encoding='UTF-8' standalone='yes'?>"
        + "<smil baseProfile='Language' version='3.0' xml:id='s-1' xmlns='http://www.w3.org/ns/SMIL'>"
        + "<head xml:id='h-1'><paramGroup xml:id='pg-1'>"
        + "<param value='track-1' name='track-id' valuetype='data' xml:id='param-1'/>"
        + "<param value='video.mp4' name='track-src' valuetype='data' xml:id='param-2'/>"
        + "<param value='presenter/work' name='track-flavor' valuetype='data' xml:id='param-3'/>"
        + "</paramGroup></head><body xml:id='b-1'><par xml:id='par-1'>"
        + "<video src='video.mp4' paramGroup='pg-1' clipEnd='5000ms' clipBegin='1000ms' xml:id='v-1'/>"
        + "</par></body></smil>";
    Smil smil = smilService.fromXml(smilXml).getSmil();
    assertJob(remote.processSmil(smil, "pg-1", ComposerService.VIDEO_ONLY, List.of(PROFILE)), "ProcessSmil",
        "/internal/composer/ffmpeg/processsmil");
  }

  @Test
  void theArgumentsOfTheCreatedJobAreThoseTheProxySent() throws Exception {
    Job job = remote.trim(video, PROFILE, 100, 500);
    Job stored = registry.getJob(job.getId());
    List<String> arguments = stored.getArguments();
    assertEquals(PROFILE, arguments.get(0));
    assertEquals(video.getIdentifier(), ((Track) MediaPackageElementParser.getFromXml(arguments.get(1))).getIdentifier());
    assertEquals("100", arguments.get(2));
    assertEquals("500", arguments.get(3));
  }

  @Test
  void aFailureOfTheEndpointIsReportedAsEncoderException() {
    // the synchronous operations run in the endpoint; the workspace of the test has no file, so they fail with a 500
    assertThrows(EncoderException.class, () -> remote.imageSync(video, "player-preview.http", 1.0));
    assertThrows(EncoderException.class, () -> remote.convertImageSync(image, "search-cover.http"));
  }
}
