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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.opencastproject.authorization.xacml.XACMLAuthorizationConfig.MergeMode;

import org.junit.Test;

import java.util.Map;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;

public class XACMLAuthorizationConfigTest {

  private static XACMLAuthorizationConfig config(Map<String, String> properties) {
    return new SmallRyeConfigBuilder()
        .withMapping(XACMLAuthorizationConfig.class)
        .withSources(new PropertiesConfigSource(properties, "test", 100))
        .build()
        .getConfigMapping(XACMLAuthorizationConfig.class);
  }

  @Test
  public void defaultIsOverride() {
    assertEquals(MergeMode.OVERRIDE, config(Map.of()).mergeMode());
  }

  @Test
  public void acceptsTheOldLowerCaseValues() {
    // the old cfg file documents lower case values (merge.mode = roles)
    assertEquals(MergeMode.ROLES, config(Map.of("opencast.authorization-xacml.merge-mode", "roles")).mergeMode());
    assertEquals(MergeMode.ACTIONS, config(Map.of("opencast.authorization-xacml.merge-mode", "actions")).mergeMode());
    assertEquals(MergeMode.OVERRIDE, config(Map.of("opencast.authorization-xacml.merge-mode", "override")).mergeMode());
  }

  @Test
  public void invalidValueFailsAtStartup() {
    // the old service logged a warning and used override; a typed mapping refuses to start instead
    assertThrows(Exception.class, () -> config(Map.of("opencast.authorization-xacml.merge-mode", "bogus")));
  }
}
