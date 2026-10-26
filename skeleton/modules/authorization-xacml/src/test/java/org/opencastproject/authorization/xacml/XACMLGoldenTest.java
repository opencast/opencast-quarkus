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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.opencastproject.mediapackage.MediaPackage;
import org.opencastproject.mediapackage.identifier.Id;
import org.opencastproject.security.api.AccessControlEntry;
import org.opencastproject.security.api.AccessControlList;

import org.easymock.EasyMock;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Compares {@link XACMLUtils} with the output of the old, jboss-xacml based implementation, recorded in
 * {@code src/test/resources/golden} (see the README there).
 */
public class XACMLGoldenTest {

  private static Path golden(String sub) throws URISyntaxException {
    return Path.of(XACMLGoldenTest.class.getResource("/golden/" + sub).toURI());
  }

  private static String unescape(String s) {
    final StringBuilder b = new StringBuilder();
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c == '\\') {
        char n = s.charAt(++i);
        b.append(n == 't' ? '\t' : n == 'n' ? '\n' : n == 'r' ? '\r' : n);
      } else {
        b.append(c);
      }
    }
    return b.toString();
  }

  /** Splits at LF only (the escaped files never contain a raw CR or LF inside a field). */
  private static List<String> lines(Path p) throws IOException {
    final String content = Files.readString(p, StandardCharsets.UTF_8);
    final List<String> result = new ArrayList<>(List.of(content.split("\n", -1)));
    if (!result.isEmpty() && result.get(result.size() - 1).isEmpty()) {
      result.remove(result.size() - 1);
    }
    return result;
  }

  private static AccessControlEntry entry(String line) {
    final String[] f = line.split("\t", -1);
    assertEquals(line, 3, f.length);
    return new AccessControlEntry(unescape(f[0]), unescape(f[1]), Boolean.parseBoolean(f[2]));
  }

  private static List<Path> files(String dir, String suffix) throws Exception {
    try (Stream<Path> s = Files.list(golden(dir))) {
      return s.filter(p -> p.toString().endsWith(suffix)).sorted().collect(Collectors.toList());
    }
  }

  /** A media package with an arbitrary identifier; real ones are restricted, but the escaping must not depend on it. */
  private static MediaPackage mediaPackage(String id) {
    final Id identifier = new Id() {
      @Override
      public String toString() {
        return id;
      }
    };
    final MediaPackage mp = EasyMock.createNiceMock(MediaPackage.class);
    EasyMock.expect(mp.getIdentifier()).andReturn(identifier).anyTimes();
    EasyMock.replay(mp);
    return mp;
  }

  @Test
  public void generatesTheSameBytesAsTheOldImplementation() throws Exception {
    final List<Path> cases = files("gen", ".acl");
    assertTrue("golden cases found", cases.size() >= 10);
    for (Path acl : cases) {
      final List<String> lines = lines(acl);
      final MediaPackage mp = mediaPackage(unescape(lines.get(0)));
      final AccessControlList list = new AccessControlList();
      lines.stream().skip(1).map(XACMLGoldenTest::entry).forEach(list.getEntries()::add);

      final String name = acl.getFileName().toString();
      final String expected = Files.readString(Path.of(acl.toString().replaceAll("\\.acl$", ".xacml")),
          StandardCharsets.UTF_8);
      assertEquals(name, expected, XACMLUtils.getXacml(mp, list));
    }
  }

  @Test
  public void parsesLikeTheOldImplementation() throws Exception {
    final List<Path> cases = files("parse", ".xacml");
    assertTrue("golden cases found", cases.size() >= 30);
    int rejected = 0;
    for (Path xacml : cases) {
      final String name = xacml.getFileName().toString();
      final List<String> expected = lines(Path.of(xacml.toString().replaceAll("\\.xacml$", ".expected")));
      final byte[] bytes = Files.readAllBytes(xacml);
      if (expected.equals(List.of("REJECT"))) {
        rejected++;
        try {
          XACMLUtils.parseXacml(new ByteArrayInputStream(bytes));
          fail(name + " should be rejected");
        } catch (XACMLParsingException e) {
          assertNotNull(e.getMessage());
        }
      } else {
        final List<AccessControlEntry> entries = XACMLUtils.parseXacml(new ByteArrayInputStream(bytes)).getEntries();
        assertEquals(name, expected.stream().map(XACMLGoldenTest::entry).collect(Collectors.toList()), entries);
      }
    }
    assertTrue("rejecting cases found", rejected >= 8);
  }

  @Test
  public void generatedDocumentsAreReadBackUnchanged() throws Exception {
    // not a golden comparison, but guards the golden inputs themselves: every generated document with only
    // non-empty fields must parse back to its input
    for (Path acl : files("gen", ".acl")) {
      final List<String> lines = lines(acl);
      final List<AccessControlEntry> in = lines.stream().skip(1).map(XACMLGoldenTest::entry)
          .collect(Collectors.toList());
      if (in.stream().anyMatch(e -> e.getAction().isEmpty() || e.getRole().isEmpty())) {
        continue;
      }
      final String xacml = Files.readString(Path.of(acl.toString().replaceAll("\\.acl$", ".xacml")));
      assertEquals(acl.getFileName().toString(), in,
          XACMLUtils.parseXacml(new ByteArrayInputStream(xacml.getBytes(StandardCharsets.UTF_8))).getEntries());
    }
    assertFalse(files("gen", ".xacml").isEmpty());
  }
}
