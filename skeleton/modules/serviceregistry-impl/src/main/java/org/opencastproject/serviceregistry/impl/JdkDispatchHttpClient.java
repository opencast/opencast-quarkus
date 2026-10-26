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

package org.opencastproject.serviceregistry.impl;

import io.quarkus.arc.DefaultBean;
import io.quarkus.tls.TlsConfigurationRegistry;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.stream.Collectors;

import javax.net.ssl.SSLContext;

/**
 * Default {@link DispatchHttpClient}: JDK {@link HttpClient} presenting the client certificate of the TLS registry
 * configuration {@value #TLS_CONFIGURATION}. Without such a configuration (plain HTTP development setups) the default
 * SSL context is used.
 */
@ApplicationScoped
@DefaultBean
public class JdkDispatchHttpClient implements DispatchHttpClient {

  /** Name of the TLS registry configuration of the node (ADR-0006, mtls-spike). */
  public static final String TLS_CONFIGURATION = "node";

  private static final Logger logger = LoggerFactory.getLogger(JdkDispatchHttpClient.class);

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  @Inject
  TlsConfigurationRegistry tlsRegistry;

  private volatile HttpClient client;

  private HttpClient client() throws IOException {
    HttpClient c = client;
    if (c == null) {
      synchronized (this) {
        if (client == null) {
          try {
            var builder = HttpClient.newBuilder().connectTimeout(TIMEOUT);
            var tls = tlsRegistry.get(TLS_CONFIGURATION);
            if (tls.isPresent()) {
              SSLContext ssl = tls.get().createSSLContext();
              builder.sslContext(ssl);
            } else {
              logger.debug("No TLS configuration '{}': requests to other nodes present no client certificate",
                  TLS_CONFIGURATION);
            }
            client = builder.build();
          } catch (Exception e) {
            throw new IOException("Unable to create the node HTTP client", e);
          }
        }
        c = client;
      }
    }
    return c;
  }

  @Override
  public Response post(String url, Map<String, String> headers, Map<String, String> formParameters)
      throws IOException {
    String body = formParameters.entrySet().stream()
        .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "="
            + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
        .collect(Collectors.joining("&"));
    var request = HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT)
        .header("Content-Type", "application/x-www-form-urlencoded")
        .POST(HttpRequest.BodyPublishers.ofString(body));
    headers.forEach(request::header);
    return send(request.build());
  }

  @Override
  public Response head(String url) throws IOException {
    return send(HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT)
        .method("HEAD", HttpRequest.BodyPublishers.noBody()).build());
  }

  private Response send(HttpRequest request) throws IOException {
    try {
      var response = client().send(request, HttpResponse.BodyHandlers.ofString());
      return new Response(response.statusCode(), response.body());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IOException(e);
    }
  }
}
