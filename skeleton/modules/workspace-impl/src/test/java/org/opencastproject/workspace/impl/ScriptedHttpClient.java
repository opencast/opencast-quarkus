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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;

/** Scripted {@link WorkspaceHttpClient}: answers requests with the queued responses and records the requests. */
public class ScriptedHttpClient implements WorkspaceHttpClient {

  /** A recorded request. */
  public static final class Request {
    public final String method;
    public final URI uri;
    public final Map<String, String> headers;

    Request(String method, URI uri, Map<String, String> headers) {
      this.method = method;
      this.uri = uri;
      this.headers = headers;
    }
  }

  public final List<Request> requests = new ArrayList<>();
  private final Queue<Response> responses = new LinkedList<>();

  public ScriptedHttpClient respond(int status, byte[] body, Map<String, String> headers) {
    responses.add(new Response() {
      @Override
      public int status() {
        return status;
      }

      @Override
      public Optional<String> header(String name) {
        return Optional.ofNullable(headers.get(name));
      }

      @Override
      public InputStream body() {
        return new ByteArrayInputStream(body);
      }

      @Override
      public void close() {
      }
    });
    return this;
  }

  public ScriptedHttpClient respond(int status) {
    return respond(status, new byte[0], Map.of());
  }

  @Override
  public Response execute(String method, URI uri, Map<String, String> headers) throws IOException {
    requests.add(new Request(method, uri, headers));
    final Response response = responses.poll();
    if (response == null) {
      throw new IOException("No scripted response for " + method + " " + uri);
    }
    return response;
  }
}
