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

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.annotation.XmlRootElement;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The JAXB root classes the providers handle and their contexts, one per class. */
final class JaxbTypes {

  private static final Map<Class<?>, JAXBContext> CONTEXTS = new ConcurrentHashMap<>();

  private JaxbTypes() {
  }

  /** Whether the class is a JAXB root element: the API classes mark their wire format with {@code XmlRootElement}. */
  static boolean isRoot(Class<?> type) {
    return type.isAnnotationPresent(XmlRootElement.class);
  }

  /**
   * One context per class, as the old REST stack did. A context for all JAXB classes of the application fails (the API
   * modules have several classes of the same XML type name and classes with interface typed fields that are only ever
   * used as part of other types).
   */
  static JAXBContext contextFor(Class<?> type) throws JAXBException {
    JAXBContext context = CONTEXTS.get(type);
    if (context == null) {
      context = JAXBContext.newInstance(type);
      CONTEXTS.put(type, context);
    }
    return context;
  }
}
