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
import java.util.Map;

/**
 * The little the registry needs from an HTTP client to talk to other nodes: the dispatch request and the heartbeat.
 * The default implementation ({@link JdkDispatchHttpClient}) uses the JDK client with the TLS registry configuration
 * {@code node} (client certificate, ADR-0006). The node client of the {@code RemoteBase} work can replace it by
 * providing a CDI bean of this type, see the L3-A report; no change in the registry is needed.
 */
public interface DispatchHttpClient {

  /** Status and body of a response. */
  record Response(int status, String body) {
  }

  /** POST the form parameters (url-encoded) with the given extra headers. */
  Response post(String url, Map<String, String> headers, Map<String, String> formParameters) throws IOException;

  /** HEAD request. */
  Response head(String url) throws IOException;
}
