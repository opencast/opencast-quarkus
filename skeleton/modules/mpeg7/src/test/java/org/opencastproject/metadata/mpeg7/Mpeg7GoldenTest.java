/**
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

package org.opencastproject.metadata.mpeg7;

import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

import java.io.InputStream;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Golden test: the sample catalog is parsed and serialised; the result must equal (as XML, ignoring attribute order and
 * whitespace) what the reference implementation (Opencast 21 mpeg7 module) produced for the same input. The golden
 * file was generated with that reference.
 */
public class Mpeg7GoldenTest {

  private static Document dom(InputStream in) throws Exception {
    DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
    f.setNamespaceAware(true);
    f.setIgnoringElementContentWhitespace(true);
    f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
    Document d = f.newDocumentBuilder().parse(in);
    d.normalizeDocument();
    return d;
  }

  @Test
  public void serialisedCatalogEqualsReferenceOutput() throws Exception {
    Mpeg7CatalogService service = new Mpeg7CatalogService();
    Mpeg7Catalog catalog;
    try (InputStream in = getClass().getResourceAsStream("/mpeg7.xml")) {
      catalog = service.load(in);
    }
    Document actual;
    try (InputStream out = service.serialize(catalog)) {
      actual = dom(out);
    }
    Document expected;
    try (InputStream in = getClass().getResourceAsStream("/golden/mpeg7-reference-serialized.xml")) {
      expected = dom(in);
    }
    Node a = actual.getDocumentElement();
    Node e = expected.getDocumentElement();
    assertTrue("serialised catalog differs from reference output", e.isEqualNode(a));
  }
}
