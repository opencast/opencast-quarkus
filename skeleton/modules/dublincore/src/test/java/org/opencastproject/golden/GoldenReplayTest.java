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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.opencastproject.golden.L1.Case;
import org.opencastproject.golden.L1.Out;
import org.opencastproject.golden.L1.Suite;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.custommonkey.xmlunit.Diff;
import org.custommonkey.xmlunit.XMLUnit;
import org.junit.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Replays the L1 golden files of dublincore that were recorded from the reference build (see {@code golden/record.sh}) against the
 * ported classes. The actual results are also written to {@code target/golden/<suite>.json}, in the same format, so
 * that {@code oc-harness l1-compare harness/golden/l1/<suite>.json target/golden/<suite>.json} gives the readable
 * report.
 */
public class GoldenReplayTest {

  /** Class names that moved with the jakarta namespace change; the recording holds the reference's names. */
  private static String portedClassName(String name) {
    return name == null ? null : name.replaceFirst("^javax\\.(xml\\.bind|persistence|ws\\.rs|servlet)\\.",
        "jakarta.$1.");
  }

  private static JsonObject readGolden(String suite) throws Exception {
    try (InputStream in = GoldenReplayTest.class.getResourceAsStream("/golden/l1/" + suite + ".json")) {
      assertTrue("no recording for suite " + suite, in != null);
      try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
        return JsonParser.parseReader(r).getAsJsonObject();
      }
    }
  }

  private static final java.util.regex.Pattern UUID = java.util.regex.Pattern
      .compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

  /** Generated ids (the ids of streams, for example) are numbered in the order of their appearance. */
  static String numberUuids(String s) {
    java.util.Map<String, String> ids = new java.util.HashMap<>();
    java.util.regex.Matcher m = UUID.matcher(s);
    StringBuilder out = new StringBuilder();
    while (m.find()) {
      m.appendReplacement(out, ids.computeIfAbsent(m.group(), k -> "uuid-" + ids.size()));
    }
    m.appendTail(out);
    return out.toString();
  }

  private static Out normalize(Out o) {
    JsonObject j = o.toJson();
    switch (o.kind) {
      case "json":
        return Out.json(JsonParser.parseString(numberUuids(L1.GSON.toJson(o.json))));
      case "xml":
        return Out.xml(numberUuids(o.text));
      case "text":
        return Out.text(numberUuids(o.text));
      default:
        return o;
    }
  }

  /** The cases whose results are known to differ from the reference, with the reason (deviations.json). */
  private static java.util.Map<String, String> deviations() throws Exception {
    java.util.Map<String, String> result = new java.util.HashMap<>();
    try (InputStream in = GoldenReplayTest.class.getResourceAsStream("/golden/l1/deviations.json");
        Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
      for (JsonElement e : JsonParser.parseReader(r).getAsJsonArray()) {
        JsonObject d = e.getAsJsonObject();
        result.put(d.get("suite").getAsString() + "/" + d.get("case").getAsString(), d.get("reason").getAsString());
      }
    }
    return result;
  }

  private static String describe(Out o) {
    return L1.GSON.toJson(o.toJson());
  }

  private static boolean sameXml(String expected, String actual) throws Exception {
    XMLUnit.setIgnoreWhitespace(true);
    XMLUnit.setIgnoreComments(true);
    return new Diff(expected, actual).similar();
  }

  private static java.util.TimeZone defaultZone;

  @org.junit.BeforeClass
  public static void useUtc() {
    defaultZone = java.util.TimeZone.getDefault();
    java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
  }

  @org.junit.AfterClass
  public static void restoreZone() {
    java.util.TimeZone.setDefault(defaultZone);
  }

  @Test
  public void replayAllSuites() throws Exception {
    List<String> failures = new ArrayList<>();
    java.util.Map<String, String> deviations = deviations();
    int cases = 0;
    int deviating = 0;
    for (Suite suite : Suites.ALL) {
      JsonObject golden = readGolden(suite.name());
      assertEquals(suite.name(), golden.get("suite").getAsString());
      JsonObject actualFile = new JsonObject();
      actualFile.addProperty("schema", 1);
      actualFile.addProperty("level", "L1");
      actualFile.addProperty("suite", suite.name());
      actualFile.addProperty("subject", suite.subject());
      var actualCases = new com.google.gson.JsonArray();
      for (JsonElement e : golden.getAsJsonArray("cases")) {
        JsonObject c = e.getAsJsonObject();
        Case cs = L1.toCase(c, Paths.get("."));
        Out expected = Out.fromJson(c.getAsJsonObject("output"));
        JsonObject recorded = L1.record(suite, cs);
        actualCases.add(recorded);
        Out actual = Out.fromJson(recorded.getAsJsonObject("output"));
        cases++;
        String problem = compare(normalize(expected), normalize(actual));
        String key = suite.name() + "/" + cs.id;
        if (deviations.containsKey(key)) {
          deviating++;
          if (problem == null) {
            failures.add(key + ": is listed in deviations.json but equals the reference; remove the entry");
          }
        } else if (problem != null) {
          failures.add(key + ": " + problem);
        }
      }
      actualFile.add("cases", actualCases);
      Path target = Paths.get("target/golden");
      Files.createDirectories(target);
      Files.write(target.resolve(suite.name() + ".json"),
          (L1.GSON.toJson(actualFile) + "\n").getBytes(StandardCharsets.UTF_8));
    }
    assertTrue("no cases replayed", cases > 0);
    assertEquals("deviations.json lists cases that do not exist", deviations.size(), deviating);
    assertTrue("Differences to the reference recordings (" + failures.size() + " of " + cases + " cases):\n"
        + String.join("\n", failures), failures.isEmpty());
  }

  private static String compare(Out expected, Out actual) throws Exception {
    if (!expected.kind.equals(actual.kind)) {
      return "expected a " + expected.kind + " but got\n" + describe(actual);
    }
    switch (expected.kind) {
      case "json":
        return expected.json.equals(actual.json) ? null
            : "expected\n" + L1.GSON.toJson(expected.json) + "\nbut got\n" + L1.GSON.toJson(actual.json);
      case "xml":
        return sameXml(expected.text, actual.text) ? null
            : "expected\n" + expected.text + "\nbut got\n" + actual.text;
      case "text":
        return expected.text.equals(actual.text) ? null
            : "expected\n" + expected.text + "\nbut got\n" + actual.text;
      default:
        if (!portedClassName(expected.exceptionClass).equals(actual.exceptionClass)
            || !java.util.Objects.equals(expected.exceptionMessage, actual.exceptionMessage)) {
          return "expected exception " + expected.exceptionClass + ": " + expected.exceptionMessage + " but got "
              + actual.exceptionClass + ": " + actual.exceptionMessage;
        }
        return null;
    }
  }
}
