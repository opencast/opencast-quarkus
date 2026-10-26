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

package org.opencastproject.rest.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.serviceregistry.api.JaxbServiceHealth;
import org.opencastproject.serviceregistry.api.JaxbServiceRegistrationList;

import jakarta.ws.rs.core.MediaType;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/** The element names and the wrapping of the old JSON and XML output, without any server. */
public class ProvidersTest {

  private static String xml(Object entity) throws Exception {
    var out = new ByteArrayOutputStream();
    new JaxbXmlMessageBodyProvider().writeTo(entity, entity.getClass(), entity.getClass(), null,
        MediaType.TEXT_XML_TYPE, null, out);
    return out.toString(StandardCharsets.UTF_8);
  }

  private static String json(Object entity) throws Exception {
    var out = new ByteArrayOutputStream();
    new JaxbJsonMessageBodyWriter().writeTo(entity, entity.getClass(), entity.getClass(), null,
        MediaType.APPLICATION_JSON_TYPE, null, out);
    return out.toString(StandardCharsets.UTF_8);
  }

  @Test
  void jaxbRootClassesAreHandledAndOthersAreNot() {
    var xml = new JaxbXmlMessageBodyProvider();
    var json = new JaxbJsonMessageBodyWriter();
    assertTrue(xml.isWriteable(JaxbServiceHealth.class, null, null, MediaType.TEXT_XML_TYPE));
    assertTrue(xml.isReadable(JaxbServiceHealth.class, null, null, MediaType.TEXT_XML_TYPE));
    assertTrue(json.isWriteable(JaxbServiceHealth.class, null, null, MediaType.APPLICATION_JSON_TYPE));
    assertFalse(xml.isWriteable(String.class, null, null, MediaType.TEXT_XML_TYPE));
    assertFalse(json.isWriteable(java.util.List.class, null, null, MediaType.APPLICATION_JSON_TYPE));
  }

  @Test
  void xmlUsesTheNamespaceAndElementsOfTheClass() throws Exception {
    String written = xml(new JaxbServiceHealth(3, 2, 1));
    assertTrue(written.contains("<health xmlns=\"http://serviceregistry.opencastproject.org\">"), written);
    assertTrue(written.contains("<healthy>3</healthy><warning>2</warning><error>1</error>"), written);
  }

  @Test
  void xmlCanBeReadBack() throws Exception {
    var bytes = xml(new JaxbServiceHealth(3, 2, 1)).getBytes(StandardCharsets.UTF_8);
    @SuppressWarnings("unchecked")
    Object read = new JaxbXmlMessageBodyProvider().readFrom((Class<Object>) (Class<?>) JaxbServiceHealth.class, null,
        null, MediaType.TEXT_XML_TYPE, null, new ByteArrayInputStream(bytes));
    assertEquals(JaxbServiceHealth.class, read.getClass());
    assertEquals(xml(new JaxbServiceHealth(3, 2, 1)), xml(read));
  }

  @Test
  void jsonIsWrappedInTheRootElementAndUsesTheElementNames() throws Exception {
    assertEquals("{\"health\":{\"healthy\":3,\"warning\":2,\"error\":1}}", json(new JaxbServiceHealth(3, 2, 1)));
    // a list wrapper: {"services":{"service":[...]}} as the old stack wrote it
    assertEquals("{\"services\":{\"service\":[]}}", json(new JaxbServiceRegistrationList()));
  }
}
