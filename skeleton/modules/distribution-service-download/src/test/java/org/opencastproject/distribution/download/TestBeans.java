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

import org.opencastproject.security.api.TrustedHttpClient;
import org.opencastproject.serviceregistry.api.ServiceRegistry;
import org.opencastproject.workspace.api.Workspace;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;

import org.apache.http.HttpResponse;
import org.apache.http.HttpVersion;
import org.apache.http.message.BasicHttpResponse;
import org.apache.http.message.BasicStatusLine;

import java.io.File;
import java.lang.reflect.Proxy;
import java.net.URI;

/** What the node provides to the service in a distribution; stubs for the QuarkusTest. */
public class TestBeans {

  @Produces
  @ApplicationScoped
  ServiceRegistry registry() {
    return (ServiceRegistry) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {ServiceRegistry.class},
        (proxy, method, args) -> {
          throw new UnsupportedOperationException(method.getName());
        });
  }

  /** Resolves every URI to the test resource with the name of its last path segment. */
  @Produces
  @ApplicationScoped
  Workspace workspace() {
    return (Workspace) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Workspace.class},
        (proxy, method, args) -> {
          if (method.getName().equals("get")) {
            String[] segments = ((URI) args[0]).getPath().split("/");
            return new File(getClass().getResource("/mediapackage.xml").toURI()).getParentFile()
                .toPath().resolve(segments[segments.length - 1]).toFile();
          }
          throw new UnsupportedOperationException(method.getName());
        });
  }

  @Produces
  @ApplicationScoped
  TrustedHttpClient client() {
    return new TrustedHttpClient() {
      @Override
      public HttpResponse execute(org.apache.http.client.methods.HttpUriRequest request) {
        return new BasicHttpResponse(new BasicStatusLine(HttpVersion.HTTP_1_1, 200, "OK"));
      }

      @Override
      public HttpResponse execute(org.apache.http.client.methods.HttpUriRequest request, int connectionTimeout,
          int socketTimeout) {
        return execute(request);
      }

      @Override
      public void close(HttpResponse response) {
      }
    };
  }
}
