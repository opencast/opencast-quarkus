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

package org.opencastproject.serviceregistry.impl.endpoint;

/** HTTP status codes as compile time constants for the annotations of the endpoints. */
final class StatusCodes {

  static final int SC_OK = 200;
  static final int SC_CREATED = 201;
  static final int SC_NO_CONTENT = 204;
  static final int SC_BAD_REQUEST = 400;
  static final int SC_NOT_FOUND = 404;
  static final int SC_CONFLICT = 409;
  static final int SC_INTERNAL_SERVER_ERROR = 500;
  static final int SC_SERVICE_UNAVAILABLE = 503;

  private StatusCodes() {
  }
}
