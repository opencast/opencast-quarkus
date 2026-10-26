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

package org.opencastproject.composer.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

/** Parsing of the profile XML that is part of the job payload / REST contract (JAXB, jakarta namespace). */
public class EncodingProfileBuilderTest {

  private static final String BODY = "<name>mp4 preview</name><outputmediatype>Visual</outputmediatype>"
          + "<mimetype>video/mp4</mimetype><inputmediatype>Visual</inputmediatype>"
          + "<extensions><extension key=\"ffmpeg.command\">-i #{in.video.path} #{out.dir}/#{out.name}</extension>"
          + "</extensions><jobLoad>2.5</jobLoad>";
  private static final String NS = " xmlns=\"http://composer.opencastproject.org\"";

  @Test
  public void parsesProfile() throws Exception {
    EncodingProfile p = EncodingProfileBuilder.getInstance()
            .parseProfile(stream("<profile" + NS + " id=\"mp4-preview\">" + BODY + "</profile>"));
    assertEquals("mp4-preview", p.getIdentifier());
    assertEquals("mp4 preview", p.getName());
    assertEquals(EncodingProfile.MediaType.Visual, p.getOutputType());
    assertEquals("video/mp4", p.getMimeType());
    assertEquals(2.5f, p.getJobLoad(), 0.0001f);
    assertTrue(p.getExtension("ffmpeg.command").startsWith("-i "));
  }

  @Test
  public void parsesProfileList() throws Exception {
    EncodingProfileList l = EncodingProfileBuilder.getInstance().parseProfileList(
            stream("<profiles" + NS + "><profile id=\"mp4-preview\">" + BODY + "</profile></profiles>"));
    assertEquals(1, l.getProfiles().size());
    assertEquals("mp4-preview", l.getProfiles().get(0).getIdentifier());
  }

  private static ByteArrayInputStream stream(String s) {
    return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));
  }
}
