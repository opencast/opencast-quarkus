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

import org.opencastproject.security.api.TrustedHttpClient;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.apache.http.HttpResponse;
import org.apache.http.client.entity.UrlEncodedFormEntity;
import org.apache.http.client.methods.HttpHead;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.message.BasicNameValuePair;
import org.apache.http.util.EntityUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * {@link DispatchHttpClient} backed by the node client (mTLS, node identity, current-job header), which replaces the
 * JDK based {@link JdkDispatchHttpClient} default as soon as the {@code node-client} module is on the classpath.
 */
@ApplicationScoped
public class NodeDispatchHttpClient implements DispatchHttpClient {

  @Inject
  TrustedHttpClient client;

  @Override
  public Response post(String url, Map<String, String> headers, Map<String, String> formParameters)
      throws IOException {
    var post = new HttpPost(url);
    headers.forEach(post::setHeader);
    post.setEntity(new UrlEncodedFormEntity(formParameters.entrySet().stream()
        .map(e -> new BasicNameValuePair(e.getKey(), e.getValue())).collect(Collectors.toList()),
        StandardCharsets.UTF_8));
    return execute(post);
  }

  @Override
  public Response head(String url) throws IOException {
    return execute(new HttpHead(url));
  }

  private Response execute(HttpUriRequest request) throws IOException {
    HttpResponse response = client.execute(request);
    try {
      String body = response.getEntity() == null ? "" : EntityUtils.toString(response.getEntity(), StandardCharsets.UTF_8);
      return new Response(response.getStatusLine().getStatusCode(), body);
    } finally {
      client.close(response);
    }
  }
}
