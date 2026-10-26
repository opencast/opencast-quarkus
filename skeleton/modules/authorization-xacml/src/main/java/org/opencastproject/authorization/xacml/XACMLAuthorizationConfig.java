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
package org.opencastproject.authorization.xacml;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Configuration of the {@link XACMLAuthorizationService} (old file
 * {@code etc/org.opencastproject.authorization.xacml.XACMLAuthorizationService.cfg}, key {@code merge.mode}).
 */
@ConfigMapping(prefix = "opencast.authorization-xacml")
public interface XACMLAuthorizationConfig {

  /** How the series and the episode ACL are combined if a media package has both. */
  enum MergeMode {
    /** The episode ACL replaces the series ACL completely. */
    OVERRIDE,
    /** The ACLs are merged by role; the episode's rule wins for a role defined in both. */
    ROLES,
    /** The ACLs are merged by (role, action); the episode's rule wins for a tuple defined in both. */
    ACTIONS
  }

  /**
   * Relationship between series and episode ACLs if both are attached to an event: {@code override}, {@code roles} or
   * {@code actions}. Changing it takes effect for newly processed events only; ACLs are cached in several places
   * (search indexes, publications). Old key: {@code merge.mode}.
   */
  @WithDefault("override")
  MergeMode mergeMode();
}
