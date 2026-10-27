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

package org.opencastproject.composer.impl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.opencastproject.composer.api.EncodingProfile;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import org.junit.Test;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * L1 golden cases (SPEC section 6, ADR-0009) for the encoding profiles that Opencast ships ({@code etc/encoding}, copied
 * to {@code src/test/resources/shipped/encoding}): the parsed profile (name, types, suffixes, job load, extension keys)
 * and the ffmpeg command line that {@link EncoderEngine} builds from it for fixed inputs.
 *
 * <p>The files in {@code src/test/resources/golden/l1} are recorded from the {@code EncoderEngine} and the profile
 * parser of this module, which are line-for-line the reference classes of {@code composer-ffmpeg} (only the
 * {@code javax.activation} import and the source of a profile - a content id instead of a file - differ). Recording
 * from the reference jars was not possible (the reference classes are not built in this checkout); re-record with
 * {@code -Dgolden.record=true} after a deliberate change and check the diff.
 */
public class ShippedProfilesGoldenTest {

  private static final Path SHIPPED = Path.of("src/test/resources/shipped/encoding/opencast.properties");
  private static final Path COMMANDS = Path.of("src/test/resources/golden/l1/composer-commands.json");
  private static final Path PROFILES = Path.of("src/test/resources/golden/l1/composer-profiles.json");

  private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

  private static Map<String, EncodingProfile> shipped() throws Exception {
    return new TreeMap<>(new EncodingProfileScanner().loadFromProperties(SHIPPED.toFile()));
  }

  /** The substitutions that the encoder engine makes for one video and one audio input; fixed values. */
  private static Map<String, String> params(EncodingProfile profile) throws Exception {
    Map<String, String> params = new HashMap<>();
    for (String kind : List.of("video", "audio")) {
      params.put("in." + kind + ".path", "/data/in/lecture-" + kind + ".mp4");
      params.put("in." + kind + ".name", "lecture-" + kind);
      params.put("in." + kind + ".suffix", "mp4");
      params.put("in." + kind + ".filename", "lecture-" + kind + ".mp4");
      params.put("in." + kind + ".mimetype", "video/mp4");
    }
    params.put("out.dir", "/data/in");
    params.put("out.name", "lecture-video_OUT");
    Method process = EncoderEngine.class.getDeclaredMethod("processParameters", String.class, Map.class);
    process.setAccessible(true);
    EncoderEngine engine = new EncoderEngine("ffmpeg");
    if (profile.getSuffix() != null) {
      params.put("out.suffix", (String) process.invoke(engine, profile.getSuffix(), params));
    }
    for (String tag : profile.getTags()) {
      params.put("out.suffix." + tag, (String) process.invoke(engine, profile.getSuffix(tag), params));
    }
    // the placeholders that ComposerServiceImpl sets per operation
    params.put("time", "12.5");
    params.put("trim.start", "05.00000");
    params.put("trim.duration", "10.00000");
    return params;
  }

  @SuppressWarnings("unchecked")
  private static List<String> command(EncodingProfile profile) throws Exception {
    Method build = EncoderEngine.class.getDeclaredMethod("buildCommand", EncodingProfile.class, Map.class);
    build.setAccessible(true);
    return (List<String>) build.invoke(new EncoderEngine("ffmpeg"), profile, params(profile));
  }

  private static Map<String, Object> describe(EncodingProfile profile) {
    Map<String, Object> d = new TreeMap<>();
    d.put("name", profile.getName());
    d.put("output", String.valueOf(profile.getOutputType()));
    d.put("input", String.valueOf(profile.getApplicableMediaType()));
    d.put("suffix", profile.getSuffix());
    Map<String, String> suffixes = new TreeMap<>();
    for (String tag : profile.getTags()) {
      suffixes.put(tag, profile.getSuffix(tag));
    }
    d.put("suffixes", suffixes);
    d.put("jobLoad", profile.getJobLoad());
    d.put("extensions", new TreeMap<>(profile.getExtensions()));
    return d;
  }

  private static <T> void check(Path golden, T actual, java.lang.reflect.Type type) throws Exception {
    String json = GSON.toJson(actual, type) + "\n";
    if (Boolean.getBoolean("golden.record") || !Files.exists(golden)) {
      Files.createDirectories(golden.getParent());
      Files.writeString(golden, json, StandardCharsets.UTF_8);
    }
    T expected = GSON.fromJson(Files.readString(golden, StandardCharsets.UTF_8), type);
    assertEquals(GSON.toJson(expected, type), GSON.toJson(actual, type));
  }

  @Test
  public void shippedProfilesAreAllParsed() throws Exception {
    Map<String, EncodingProfile> profiles = shipped();
    assertEquals(18, profiles.size());
    assertTrue(profiles.containsKey("mp4-preview.http"));
    assertTrue(new File(SHIPPED.toString()).isFile());
  }

  @Test
  public void parsedProfilesMatchTheGolden() throws Exception {
    Map<String, Map<String, Object>> actual = new TreeMap<>();
    for (Map.Entry<String, EncodingProfile> e : shipped().entrySet()) {
      actual.put(e.getKey(), describe(e.getValue()));
    }
    check(PROFILES, actual, new TypeToken<TreeMap<String, Map<String, Object>>>() { }.getType());
  }

  @Test
  public void commandLinesMatchTheGolden() throws Exception {
    Map<String, List<String>> actual = new TreeMap<>();
    for (Map.Entry<String, EncodingProfile> e : shipped().entrySet()) {
      actual.put(e.getKey(), new ArrayList<>(command(e.getValue())));
    }
    check(COMMANDS, actual, new TypeToken<TreeMap<String, List<String>>>() { }.getType());
  }
}
