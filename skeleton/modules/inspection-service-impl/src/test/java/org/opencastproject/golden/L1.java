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

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * L1 golden files, schema 1 (see harness/docs/l1-golden.md): reading of case files, running a suite and writing the
 * result file. This class is compiled and used on both sides, against the classes of the reference build by the
 * recorder and against the ported classes by {@code GoldenReplayTest}, so it must not use anything that differs
 * between them (no javax / jakarta types, no JUnit).
 */
public final class L1 {

  public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

  private L1() {
  }

  /** The result of one case. */
  public static final class Out {
    public final String kind;
    public final JsonElement json;
    public final String text;
    public final String exceptionClass;
    public final String exceptionMessage;

    private Out(String kind, JsonElement json, String text, String exceptionClass, String exceptionMessage) {
      this.kind = kind;
      this.json = json;
      this.text = text;
      this.exceptionClass = exceptionClass;
      this.exceptionMessage = exceptionMessage;
    }

    public static Out json(JsonElement value) {
      return new Out("json", value, null, null, null);
    }

    public static Out xml(String value) {
      return new Out("xml", null, value, null, null);
    }

    public static Out text(String value) {
      return new Out("text", null, value, null, null);
    }

    public static Out exception(Throwable t) {
      return exception(t.getClass().getName(), t.getMessage());
    }

    public static Out exception(String className, String message) {
      return new Out("exception", null, null, className, message);
    }

    public JsonObject toJson() {
      JsonObject o = new JsonObject();
      o.addProperty("kind", kind);
      switch (kind) {
        case "json":
          o.add("value", json);
          break;
        case "exception":
          o.addProperty("class", exceptionClass);
          o.addProperty("message", exceptionMessage);
          break;
        default:
          o.addProperty("value", text);
      }
      return o;
    }

    public static Out fromJson(JsonObject o) {
      switch (o.get("kind").getAsString()) {
        case "json":
          return json(o.get("value"));
        case "xml":
          return xml(o.get("value").getAsString());
        case "text":
          return text(o.get("value").getAsString());
        case "exception":
          return new Out("exception", null, null, o.get("class").getAsString(),
              !o.has("message") || o.get("message").isJsonNull() ? null : o.get("message").getAsString());
        default:
          throw new IllegalArgumentException("Unknown output kind " + o);
      }
    }
  }

  /** One case: an operation of the suite applied to an input. */
  public static final class Case {
    public final String id;
    public final String op;
    public final String inputKind;
    /** The input as text; for json inputs the serialized json. */
    public final String input;

    public Case(String id, String op, String inputKind, String input) {
      this.id = id;
      this.op = op;
      this.inputKind = inputKind;
      this.input = input;
    }

    public JsonObject inputAsJson() {
      return JsonParser.parseString(input).getAsJsonObject();
    }
  }

  /** A suite applies the operations of its cases to the class under test. */
  public interface Suite {
    String name();

    String subject();

    Out run(Case c) throws Exception;
  }

  /**
   * Read the cases of a file. Inputs are inline ({@code value}) or a {@code file}, relative to the given resource
   * directory.
   */
  public static JsonObject readCasesFile(Path file) throws IOException {
    return JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
  }

  public static Case toCase(JsonObject c, Path resourceDir) throws IOException {
    JsonObject in = c.has("input") ? c.getAsJsonObject("input") : new JsonObject();
    String kind = in.has("kind") ? in.get("kind").getAsString() : "text";
    String value;
    if (in.has("file")) {
      value = Files.readString(resourceDir.resolve(in.get("file").getAsString()), StandardCharsets.UTF_8);
    } else if (!in.has("value")) {
      value = "";
    } else if ("json".equals(kind)) {
      value = GSON.toJson(in.get("value"));
    } else {
      value = in.get("value").getAsString();
    }
    return new Case(c.get("id").getAsString(), c.has("op") ? c.get("op").getAsString() : null, kind, value);
  }

  public static Out run(Suite suite, Case c) {
    try {
      return suite.run(c);
    } catch (Throwable t) {
      return Out.exception(t);
    }
  }

  /** The golden file of the given cases and their results. */
  public static JsonObject goldenFile(Suite suite, String recorder, String commit, JsonObject casesFile,
      Path resourceDir) throws IOException {
    JsonObject g = new JsonObject();
    g.addProperty("schema", 1);
    g.addProperty("level", "L1");
    g.addProperty("suite", suite.name());
    g.addProperty("subject", suite.subject());
    JsonObject from = new JsonObject();
    from.addProperty("opencast_commit", commit);
    from.addProperty("recorder", recorder);
    g.add("recorded_from", from);
    JsonArray cases = new JsonArray();
    for (JsonElement e : casesFile.getAsJsonArray("cases")) {
      Case cs = toCase(e.getAsJsonObject(), resourceDir);
      cases.add(record(suite, cs));
    }
    g.add("cases", cases);
    return g;
  }

  /** A case with its input and the output of the suite. */
  public static JsonObject record(Suite suite, Case cs) {
    JsonObject rec = new JsonObject();
    rec.addProperty("id", cs.id);
    if (cs.op != null) {
      rec.addProperty("op", cs.op);
    }
    JsonObject in = new JsonObject();
    in.addProperty("kind", cs.inputKind);
    if ("json".equals(cs.inputKind)) {
      in.add("value", JsonParser.parseString(cs.input));
    } else {
      in.addProperty("value", cs.input);
    }
    rec.add("input", in);
    rec.add("output", run(suite, cs).toJson());
    return rec;
  }
}
