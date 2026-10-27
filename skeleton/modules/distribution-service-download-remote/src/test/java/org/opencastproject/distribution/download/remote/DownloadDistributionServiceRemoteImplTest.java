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

package org.opencastproject.distribution.download.remote;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.opencastproject.distribution.api.DistributionException;
import org.opencastproject.job.api.JaxbJob;
import org.opencastproject.job.api.Job;

import org.opencastproject.job.api.JobImpl;
import org.opencastproject.job.api.JobParser;
import org.opencastproject.mediapackage.MediaPackage;
import org.opencastproject.mediapackage.MediaPackageElementParser;
import org.opencastproject.mediapackage.MediaPackageParser;
import org.opencastproject.security.api.TrustedHttpClient;
import org.opencastproject.security.api.TrustedHttpClientException;
import org.opencastproject.serviceregistry.api.ServiceRegistration;
import org.opencastproject.serviceregistry.api.ServiceRegistry;

import org.apache.commons.io.IOUtils;
import org.apache.http.HttpResponse;
import org.apache.http.HttpVersion;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.entity.StringEntity;
import org.apache.http.message.BasicHttpResponse;
import org.apache.http.message.BasicStatusLine;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** The proxy calls the download service of another node at its /internal alias with the form fields the endpoint reads. */
public class DownloadDistributionServiceRemoteImplTest {

  private final List<HttpUriRequest> requests = new ArrayList<>();
  private final List<String> bodies = new ArrayList<>();
  private DownloadDistributionServiceRemoteImpl remote;
  private MediaPackage mp;

  @Before
  public void setUp() throws Exception {
    mp = MediaPackageParser.getFromXml("<mediapackage xmlns=\"http://mediapackage.opencastproject.org\" id=\"mp-1\"/>");
    String jobXml = JobParser.toXml(new JaxbJob(new JobImpl(42L)));
    final String elementsXml = MediaPackageElementParser.getArrayAsXml(List.of());

    TrustedHttpClient client = new TrustedHttpClient() {
      @Override
      public HttpResponse execute(HttpUriRequest request) throws TrustedHttpClientException {
        requests.add(request);
        try {
          bodies.add(IOUtils.toString(((HttpPost) request).getEntity().getContent(), StandardCharsets.UTF_8));
          BasicHttpResponse response = new BasicHttpResponse(new BasicStatusLine(HttpVersion.HTTP_1_1, 200, "OK"));
          response.setEntity(new StringEntity(request.getURI().getPath().endsWith("sync") ? elementsXml : jobXml,
              StandardCharsets.UTF_8));
          return response;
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
      public void close(HttpResponse response) {
      }
    };

    ServiceRegistration registration = (ServiceRegistration) Proxy.newProxyInstance(getClass().getClassLoader(),
        new Class<?>[] {ServiceRegistration.class}, (proxy, method, args) -> switch (method.getName()) {
          case "getHost" -> "https://worker:8443";
          case "getPath" -> "/distribution/download";
          default -> throw new UnsupportedOperationException(method.getName());
        });
    ServiceRegistry registry = (ServiceRegistry) Proxy.newProxyInstance(getClass().getClassLoader(),
        new Class<?>[] {ServiceRegistry.class}, (proxy, method, args) -> {
          if (method.getName().equals("getServiceRegistrationsByLoad")) {
            assertEquals("org.opencastproject.distribution.download", args[0]);
            return List.of(registration);
          }
          throw new UnsupportedOperationException(method.getName());
        });
    remote = new DownloadDistributionServiceRemoteImpl();
    remote.setTrustedHttpClient(client);
    remote.setRemoteServiceManager(registry);
  }

  private static String field(String body, String name) throws Exception {
    for (String pair : body.split("&")) {
      if (pair.startsWith(name + "=")) {
        return URLDecoder.decode(pair.substring(name.length() + 1), StandardCharsets.UTF_8);
      }
    }
    return null;
  }

  @Test
  public void channelAndJobTypeAreThoseOfTheLocalService() {
    assertEquals("download", remote.getDistributionType());
  }

  @Test
  public void distributeCallsTheInternalAliasWithTheFormFieldsOfTheEndpoint() throws Exception {
    Job job = remote.distribute("engage-player", mp, Set.of("track-1"), false, true);
    assertEquals(42L, job.getId());
    assertEquals("https://worker:8443/internal/distribution/download", requests.get(0).getURI().toString());
    String body = bodies.get(0);
    assertEquals("engage-player", field(body, "channelId"));
    assertEquals("[\"track-1\"]", field(body, "elementId"));
    assertEquals("false", field(body, "checkAvailability"));
    assertEquals("true", field(body, "preserveReference"));
    assertTrue(field(body, "mediapackage").contains("id=\"mp-1\""));
  }

  @Test
  public void retractAndTheSyncVariantsUseTheirOwnPaths() throws Exception {
    remote.retract("engage-player", mp, "track-1");
    remote.distributeSync("engage-player", mp, "track-1");
    remote.retractSync("engage-player", mp, "track-1");
    List<String> urls = new ArrayList<>();
    for (HttpUriRequest request : requests) {
      urls.add(request.getURI().toString());
    }
    assertEquals(List.of("https://worker:8443/internal/distribution/download/retract",
        "https://worker:8443/internal/distribution/download/distributesync",
        "https://worker:8443/internal/distribution/download/retractsync"), urls);
    assertEquals("true", field(bodies.get(1), "checkAvailability"));
  }

  @Test
  public void aNodeThatCannotBeReachedIsADistributionException() {
    remote.setTrustedHttpClient(new TrustedHttpClient() {
      @Override
      public HttpResponse execute(HttpUriRequest request) throws TrustedHttpClientException {
        throw new TrustedHttpClientException(new java.net.ConnectException("refused"));
      }

      @Override
      public HttpResponse execute(HttpUriRequest request, int connectionTimeout, int socketTimeout)
          throws TrustedHttpClientException {
        return execute(request);
      }

      @Override
      public void close(HttpResponse response) {
      }
    });
    try {
      remote.distribute("engage-player", mp, "track-1");
      fail("no node answered");
    } catch (DistributionException e) {
      assertTrue(e.getMessage(), e.getMessage().contains("mp-1"));
    }
  }
}
