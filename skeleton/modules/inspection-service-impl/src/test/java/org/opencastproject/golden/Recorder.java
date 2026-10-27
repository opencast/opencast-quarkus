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

import org.opencastproject.golden.L1.Suite;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Records L1 golden files from the classes on its classpath. It is compiled and run against the classes of the
 * <em>reference</em> build by {@code golden/record.sh}; it is not run by the Maven build.
 * <p>
 * Usage: {@code Recorder <test resources dir> <output dir> [suite ...]}. For every suite it reads
 * {@code <resources>/golden/l1/<suite>.cases.json} (inputs) and writes {@code <output>/<suite>.json}.
 */
public final class Recorder {

  private Recorder() {
  }

  public static void main(String[] args) throws Exception {
    // dates are rendered in the default time zone; the replay test uses the same fixed zone
    java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
    Path resources = Paths.get(args[0]);
    Path out = Paths.get(args[1]);
    Files.createDirectories(out);
    String commit = System.getenv().getOrDefault("OC_COMMIT", "unknown");
    for (Suite suite : Suites.ALL) {
      if (args.length > 2 && !java.util.Arrays.asList(args).subList(2, args.length).contains(suite.name())) {
        continue;
      }
      Path cases = resources.resolve("golden/l1/" + suite.name() + ".cases.json");
      var golden = L1.goldenFile(suite, Recorder.class.getName(), commit, L1.readCasesFile(cases), resources);
      Path target = out.resolve(suite.name() + ".json");
      Files.write(target, (L1.GSON.toJson(golden) + "\n").getBytes(StandardCharsets.UTF_8));
      System.out.println("recorded " + target + " (" + golden.getAsJsonArray("cases").size() + " cases)");
    }
  }
}
