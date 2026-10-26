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

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.AnnotationIntrospector;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.introspect.JacksonAnnotationIntrospector;
import com.fasterxml.jackson.module.jakarta.xmlbind.JakartaXmlBindAnnotationIntrospector;

import jakarta.annotation.Priority;
import jakarta.ws.rs.InternalServerErrorException;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.ext.MessageBodyWriter;
import jakarta.ws.rs.ext.Provider;
import jakarta.xml.bind.annotation.XmlRootElement;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.TimeZone;

/**
 * Writes JSON for classes annotated with {@code @XmlRootElement} the way the old stack did (the JAXB mapping to JSON):
 * the names of the JAXB annotations, wrapped in an object named like the root element, e.g.
 * {@code {"services":{"service":[...]}}}.
 */
@Provider
@Priority(Priorities.USER - 100)
@Produces({ MediaType.APPLICATION_JSON, "application/*+json" })
public class JaxbJsonMessageBodyWriter implements MessageBodyWriter<Object> {

  private final ObjectMapper mapper = createMapper();

  static ObjectMapper createMapper() {
    ObjectMapper mapper = new ObjectMapper();
    AnnotationIntrospector jaxb = new JakartaXmlBindAnnotationIntrospector(mapper.getTypeFactory());
    // the JAXB annotations decide, Jackson's own are the fallback
    mapper.setAnnotationIntrospectors(jaxb, new JacksonAnnotationIntrospector());
    mapper.configure(MapperFeature.AUTO_DETECT_FIELDS, false);
    mapper.configure(MapperFeature.AUTO_DETECT_GETTERS, false);
    mapper.configure(MapperFeature.AUTO_DETECT_IS_GETTERS, false);
    mapper.configure(MapperFeature.AUTO_DETECT_SETTERS, false);
    mapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
    mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    SimpleDateFormat dates = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX");
    dates.setTimeZone(TimeZone.getTimeZone("UTC"));
    mapper.setDateFormat(dates);
    return mapper;
  }

  @Override
  public boolean isWriteable(Class<?> type, Type genericType, Annotation[] annotations, MediaType mediaType) {
    return JaxbTypes.isRoot(type);
  }

  @Override
  public void writeTo(Object entity, Class<?> type, Type genericType, Annotation[] annotations, MediaType mediaType,
      MultivaluedMap<String, Object> httpHeaders, OutputStream entityStream) throws IOException {
    XmlRootElement root = type.getAnnotation(XmlRootElement.class);
    String name = "##default".equals(root.name()) ? decapitalize(type.getSimpleName()) : root.name();
    try {
      mapper.writer().withRootName(name).writeValue(entityStream, entity);
    } catch (IOException e) {
      throw e;
    } catch (RuntimeException e) {
      throw new InternalServerErrorException("Unable to write " + type.getName() + " as JSON", e);
    }
  }

  private static String decapitalize(String name) {
    return name.isEmpty() ? name : Character.toLowerCase(name.charAt(0)) + name.substring(1);
  }
}
