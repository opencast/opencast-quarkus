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

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.Map;
import java.util.Optional;

/**
 * The HTTP access the workspace needs when a file is not available through the shared file system: download a file
 * (with conditional request) and poll a resource until it appears or disappears.
 * <p>
 * The default implementation is {@link JdkWorkspaceHttpClient}. A distribution that has the trusted node-to-node
 * client (mTLS, see the node client subproject) provides its own bean of this type, which replaces the default
 * ({@code @DefaultBean}).
 */
public interface WorkspaceHttpClient {

  /**
   * Execute a request. The caller closes the response.
   *
   * @param method
   *          {@code GET} or {@code HEAD}
   * @param uri
   *          the resource
   * @param headers
   *          additional request headers
   * @throws IOException
   *           if the request cannot be executed (connection problem, certificate problem, ...)
   */
  Response execute(String method, URI uri, Map<String, String> headers) throws IOException;

  /** A response. The body must be consumed before the response is closed. */
  interface Response extends Closeable {

    /** The status code. */
    int status();

    /** The first value of a response header, if present. */
    Optional<String> header(String name);

    /** The body (empty for HEAD). */
    InputStream body() throws IOException;
  }
}
