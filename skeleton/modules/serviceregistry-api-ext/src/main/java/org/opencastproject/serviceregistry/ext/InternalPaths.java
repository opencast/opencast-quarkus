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

package org.opencastproject.serviceregistry.ext;

/**
 * The path convention for node-to-node calls (ADR-0006, decision of 2026-10-15): the endpoints that other nodes call
 * are served below {@code /internal} (and require a client certificate), external endpoints keep their path.
 */
public final class InternalPaths {

  /** The prefix of all node-to-node paths. */
  public static final String PREFIX = "/internal";

  private InternalPaths() {
  }

  /** {@code /nop} -> {@code /internal/nop}; a path that already has the prefix is returned unchanged. */
  public static String of(String path) {
    if (path == null || path.isEmpty() || "/".equals(path)) {
      return PREFIX;
    }
    String p = path.startsWith("/") ? path : "/" + path;
    return isInternal(p) ? p : PREFIX + p;
  }

  /** {@code /internal/nop} -> {@code /nop}. */
  public static String external(String path) {
    if (path != null && isInternal(path)) {
      String rest = path.substring(PREFIX.length());
      return rest.isEmpty() ? "/" : rest;
    }
    return path;
  }

  public static boolean isInternal(String path) {
    return path != null && (path.equals(PREFIX) || path.startsWith(PREFIX + "/"));
  }
}
