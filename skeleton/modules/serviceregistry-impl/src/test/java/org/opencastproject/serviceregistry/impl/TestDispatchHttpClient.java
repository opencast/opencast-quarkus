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

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** A programmable {@link DispatchHttpClient} that records the requests. */
public class TestDispatchHttpClient implements DispatchHttpClient {

  /** A request as the registry sent it. */
  public record Request(String method, String url, Map<String, String> headers, Map<String, String> form) {
  }

  public final List<Request> requests = Collections.synchronizedList(new ArrayList<>());

  /** What to answer; an {@link IOException} thrown by the function simulates a node that can not be reached. */
  public volatile ThrowingFunction<Request, Response> handler = request -> new Response(204, "");

  @FunctionalInterface
  public interface ThrowingFunction<A, B> {
    B apply(A a) throws IOException;
  }

  @Override
  public Response post(String url, Map<String, String> headers, Map<String, String> formParameters)
      throws IOException {
    var request = new Request("POST", url, headers, formParameters);
    requests.add(request);
    return handler.apply(request);
  }

  @Override
  public Response head(String url) throws IOException {
    var request = new Request("HEAD", url, Map.of(), Map.of());
    requests.add(request);
    return handler.apply(request);
  }

  public List<Request> requestsTo(String urlPart) {
    synchronized (requests) {
      return requests.stream().filter(r -> r.url().contains(urlPart)).toList();
    }
  }

  public void reset() {
    requests.clear();
  }

  /** Answers with the given status for every request whose URL contains one of the given parts, else with 204/200. */
  public static Function<Request, Response> statusFor(Map<String, Integer> statusByUrlPart, int otherwise) {
    return request -> {
      for (var entry : statusByUrlPart.entrySet()) {
        if (request.url().contains(entry.getKey())) {
          return new Response(entry.getValue(), "");
        }
      }
      return new Response(otherwise, "");
    };
  }
}
