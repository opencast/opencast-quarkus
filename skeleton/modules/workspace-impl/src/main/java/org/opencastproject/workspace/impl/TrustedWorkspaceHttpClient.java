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

package org.opencastproject.workspace.impl;

import org.opencastproject.security.api.TrustedHttpClient;

import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpHead;
import org.apache.http.client.methods.HttpRequestBase;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.Map;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

/**
 * The workspace's HTTP access over the node-to-node client (mTLS, ADR-0006) when the distribution has one (a
 * {@link TrustedHttpClient} bean, subproject node-client); without it the plain {@link JdkWorkspaceHttpClient} is used.
 * This is what lets a worker node fetch a file from the working file repository of the admin node: the repository
 * URLs are HTTPS URLs of that node, whose certificate only the cluster CA vouches for.
 */
@ApplicationScoped
public class TrustedWorkspaceHttpClient implements WorkspaceHttpClient {

  @Inject
  Instance<TrustedHttpClient> trusted;

  private final JdkWorkspaceHttpClient fallback = new JdkWorkspaceHttpClient();

  @Override
  public Response execute(String method, URI uri, Map<String, String> headers) throws IOException {
    if (!trusted.isResolvable()) {
      return fallback.execute(method, uri, headers);
    }
    final TrustedHttpClient client = trusted.get();
    final HttpRequestBase request;
    switch (method) {
      case "GET":
        request = new HttpGet(uri);
        break;
      case "HEAD":
        request = new HttpHead(uri);
        break;
      default:
        throw new IllegalArgumentException("Unsupported method " + method);
    }
    headers.forEach(request::addHeader);
    final HttpResponse response = client.execute(request);
    return new Response() {
      @Override
      public int status() {
        return response.getStatusLine().getStatusCode();
      }

      @Override
      public Optional<String> header(String name) {
        return Optional.ofNullable(response.getFirstHeader(name)).map(h -> h.getValue());
      }

      @Override
      public InputStream body() throws IOException {
        return response.getEntity() == null ? InputStream.nullInputStream() : response.getEntity().getContent();
      }

      @Override
      public void close() throws IOException {
        client.close(response);
      }
    };
  }
}
