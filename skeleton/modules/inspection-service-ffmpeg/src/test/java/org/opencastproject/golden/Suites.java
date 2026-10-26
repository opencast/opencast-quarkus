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

package org.opencastproject.golden;

import org.opencastproject.golden.L1.Case;
import org.opencastproject.golden.L1.Out;
import org.opencastproject.golden.L1.Suite;
import org.opencastproject.inspection.ffmpeg.FFmpegAnalyzer;
import org.opencastproject.inspection.ffmpeg.api.MediaContainerMetadata;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * The L1 suites of inspection-service-ffmpeg: the ffprobe command line that {@link FFmpegAnalyzer} builds and the
 * interpretation of ffprobe's JSON output. Compiled against the reference build's classes by the recorder and against
 * the ported classes by the replay test, so it uses the public API only.
 *
 * <p>ffprobe itself is replaced by a small shell script ({@link #fakeFfprobe}) that records its arguments and prints a
 * fixed output (real ffprobe outputs of small media files are in {@code golden/l1/inputs}), so the suites run without
 * ffprobe and give the same result everywhere.
 */
public final class Suites {

  private Suites() {
  }

  public static final List<Suite> ALL = Collections.unmodifiableList(Arrays.asList(
      new CommandSuite(), new ParseSuite()));

  private static final String MINIMAL_OUTPUT =
      "{\"streams\": [], \"format\": {\"format_name\": \"mov,mp4,m4a,3gp,3g2,mj2\", \"duration\": \"1.0\"}}";

  /** A script that writes its arguments (one per line) to {@code args.txt}, prints {@code output} and exits. */
  private static Path fakeFfprobe(Path dir, String output, int exitCode) throws Exception {
    Files.write(dir.resolve("out.txt"), output.getBytes(StandardCharsets.UTF_8));
    Path script = dir.resolve("ffprobe-fake");
    String body = "#!/bin/sh\n"
        + "printf '%s\\n' \"$@\" > '" + dir.resolve("args.txt") + "'\n"
        + "cat '" + dir.resolve("out.txt") + "'\n"
        + "exit " + exitCode + "\n";
    Files.write(script, body.getBytes(StandardCharsets.UTF_8));
    if (!script.toFile().setExecutable(true)) {
      throw new IllegalStateException("cannot make " + script + " executable");
    }
    return script;
  }

  private static Path tempDir() throws Exception {
    return Files.createTempDirectory("ffprobe-golden");
  }

  private static void delete(Path dir) {
    File[] files = dir.toFile().listFiles();
    if (files != null) {
      for (File f : files) {
        f.delete();
      }
    }
    dir.toFile().delete();
  }

  /** The values of all public no-argument getters of the object, as strings (null stays null). */
  private static JsonObject describe(Object o) throws Exception {
    JsonObject json = new JsonObject();
    List<Method> methods = new ArrayList<>(Arrays.asList(o.getClass().getMethods()));
    methods.sort(Comparator.comparing(Method::getName));
    for (Method m : methods) {
      String n = m.getName();
      if (m.getParameterCount() != 0 || m.getDeclaringClass() == Object.class
          || !(n.startsWith("get") || n.startsWith("is")) || List.class.isAssignableFrom(m.getReturnType())) {
        continue;
      }
      Object v = m.invoke(o);
      json.addProperty(n, v == null ? null : String.valueOf(v));
    }
    return json;
  }

  private static JsonObject describe(MediaContainerMetadata md) throws Exception {
    JsonObject o = describe((Object) md);
    o.add("videoStreams", describeAll(md.getVideoStreamMetadata()));
    o.add("audioStreams", describeAll(md.getAudioStreamMetadata()));
    o.add("subtitleStreams", describeAll(md.getSubtitleStreamMetadata()));
    return o;
  }

  private static JsonArray describeAll(List<?> streams) throws Exception {
    JsonArray a = new JsonArray();
    for (Object s : streams) {
      a.add(describe(s));
    }
    return a;
  }

  /**
   * The arguments ffprobe is started with. Input: {"file": path of the media file, "accurate": frame counting}.
   * Output: the arguments, one per line (the binary itself is a fixed script).
   */
  static final class CommandSuite implements Suite {
    @Override
    public String name() {
      return "ffprobe-command";
    }

    @Override
    public String subject() {
      return "org.opencastproject.inspection.ffmpeg.FFmpegAnalyzer#analyze (command line)";
    }

    @Override
    public Out run(Case c) throws Exception {
      JsonObject in = c.inputAsJson();
      Path dir = tempDir();
      try {
        FFmpegAnalyzer analyzer = new FFmpegAnalyzer(in.get("accurate").getAsBoolean());
        analyzer.setBinary(fakeFfprobe(dir, MINIMAL_OUTPUT, 0).toString());
        analyzer.analyze(new File(in.get("file").getAsString()));
        return Out.text(new String(Files.readAllBytes(dir.resolve("args.txt")), StandardCharsets.UTF_8));
      } finally {
        delete(dir);
      }
    }
  }

  /**
   * The metadata read from the ffprobe output. Input: the output (text) and, in the case {@code op}, "parse" (frames not
   * counted), "parse-counted" or "exit:<code>" (ffprobe fails with that code).
   */
  static final class ParseSuite implements Suite {
    @Override
    public String name() {
      return "ffprobe-parse";
    }

    @Override
    public String subject() {
      return "org.opencastproject.inspection.ffmpeg.FFmpegAnalyzer#analyze (ffprobe output)";
    }

    @Override
    public Out run(Case c) throws Exception {
      Path dir = tempDir();
      try {
        int exit = c.op.startsWith("exit:") ? Integer.parseInt(c.op.substring(5)) : 0;
        FFmpegAnalyzer analyzer = new FFmpegAnalyzer("parse-counted".equals(c.op));
        String binary = fakeFfprobe(dir, c.input, exit).toString();
        analyzer.setBinary(binary);
        try {
          return Out.json(describe(analyzer.analyze(new File("/golden/" + c.id))));
        } catch (org.opencastproject.inspection.ffmpeg.api.MediaAnalyzerException e) {
          // the message names the (temporary) binary
          return Out.exception(e.getClass().getName(), e.getMessage().replace(binary, "<binary>"));
        }
      } finally {
        delete(dir);
      }
    }
  }
}
