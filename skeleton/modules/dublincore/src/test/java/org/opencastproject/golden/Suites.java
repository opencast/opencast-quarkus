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
import org.opencastproject.mediapackage.MediaPackage;
import org.opencastproject.mediapackage.MediaPackageBuilderFactory;
import org.opencastproject.mediapackage.EName;
import org.opencastproject.metadata.api.MediaPackageMetadata;
import org.opencastproject.metadata.api.MetadataValue;
import org.opencastproject.metadata.api.StaticMetadata;
import org.opencastproject.metadata.dublincore.DCMIPeriod;
import org.opencastproject.metadata.dublincore.DublinCoreCatalog;
import org.opencastproject.metadata.dublincore.DublinCoreCatalogList;
import org.opencastproject.metadata.dublincore.DublinCoreCatalogService;
import org.opencastproject.metadata.dublincore.DublinCoreJsonFormat;
import org.opencastproject.metadata.dublincore.DublinCoreUtil;
import org.opencastproject.metadata.dublincore.DublinCoreValue;
import org.opencastproject.metadata.dublincore.DublinCoreXmlFormat;
import org.opencastproject.metadata.dublincore.DublinCores;
import org.opencastproject.metadata.dublincore.EncodingSchemeUtils;
import org.opencastproject.metadata.dublincore.Precision;
import org.opencastproject.metadata.dublincore.StaticMetadataServiceDublinCoreImpl;
import org.opencastproject.workspace.api.Workspace;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The L1 suites of dublincore: catalog parsing and serialisation (XML and JSON), encoding schemes and the metadata
 * services. Compiled against the reference build's classes by the recorder and against the ported classes by the
 * replay test, hence it uses the public API only (nothing that differs between javax and jakarta).
 */
public final class Suites {

  private Suites() {
  }

  public static final List<Suite> ALL = Collections.unmodifiableList(Arrays.asList(
      new CatalogSuite(), new EncodingSuite(), new MetadataServiceSuite()));

  private static JsonObject describe(DublinCoreValue v) {
    JsonObject o = new JsonObject();
    o.addProperty("value", v.getValue());
    o.addProperty("language", v.getLanguage());
    o.addProperty("scheme", v.getEncodingScheme().isPresent() ? v.getEncodingScheme().get().toString() : null);
    return o;
  }

  private static JsonObject describeValues(DublinCoreCatalog dc) {
    JsonObject o = new JsonObject();
    java.util.TreeMap<String, List<DublinCoreValue>> sorted = new java.util.TreeMap<>();
    for (Map.Entry<EName, List<DublinCoreValue>> e : dc.getValues().entrySet()) {
      sorted.put(e.getKey().toString(), e.getValue());
    }
    for (Map.Entry<String, List<DublinCoreValue>> e : sorted.entrySet()) {
      JsonArray a = new JsonArray();
      for (DublinCoreValue v : e.getValue()) {
        a.add(describe(v));
      }
      o.add(e.getKey(), a);
    }
    return o;
  }

  /** Parsing and serialisation of catalogs, the external format of the catalogs (contract/formats.md). */
  public static final class CatalogSuite implements Suite {
    @Override
    public String name() {
      return "dublincore-catalog";
    }

    @Override
    public String subject() {
      return "DublinCoreXmlFormat#read, DublinCores#read, DublinCoreCatalog#toXmlString / toJson, "
          + "DublinCoreJsonFormat, DublinCoreCatalogList, DublinCoreUtil#calculateChecksum";
    }

    @Override
    public Out run(Case c) throws Exception {
      switch (c.op) {
        case "xml-roundtrip": {
          DublinCoreCatalog dc = DublinCoreXmlFormat.read(c.input);
          return Out.xml(dc.toXmlString());
        }
        case "xml-values": {
          DublinCoreCatalog dc = DublinCoreXmlFormat.read(c.input);
          JsonObject o = new JsonObject();
          o.addProperty("rootTag", dc.getRootTag() == null ? null : dc.getRootTag().toString());
          o.add("values", describeValues(dc));
          o.addProperty("checksum", DublinCoreUtil.calculateChecksum(dc).toString());
          return Out.json(o);
        }
        case "xml-to-json": {
          DublinCoreCatalog dc = DublinCoreXmlFormat.read(c.input);
          return Out.json(JsonParser.parseString(dc.toJson()));
        }
        case "json-to-xml": {
          DublinCoreCatalog dc = DublinCores.read(new ByteArrayInputStream(c.input.getBytes(StandardCharsets.UTF_8)));
          return Out.xml(dc.toXmlString());
        }
        case "json-values": {
          DublinCoreCatalog dc = DublinCoreJsonFormat.read(c.input);
          JsonObject o = new JsonObject();
          o.add("values", describeValues(dc));
          o.addProperty("checksum", DublinCoreUtil.calculateChecksum(dc).toString());
          return Out.json(o);
        }
        case "autodetect": {
          DublinCoreCatalog dc = DublinCores.read(new ByteArrayInputStream(c.input.getBytes(StandardCharsets.UTF_8)));
          return Out.json(describeValues(dc));
        }
        case "list-parse": {
          DublinCoreCatalogList list = DublinCoreCatalogList.parse(c.input);
          JsonObject o = new JsonObject();
          o.addProperty("totalCount", list.getTotalCount());
          o.addProperty("size", list.size());
          JsonArray cats = new JsonArray();
          for (DublinCoreCatalog dc : list.getCatalogList()) {
            cats.add(describeValues(dc));
          }
          o.add("catalogs", cats);
          o.addProperty("xml", list.getResultsAsXML());
          o.add("json", JsonParser.parseString(list.getResultsAsJson()));
          return Out.json(o);
        }
        default:
          throw new IllegalArgumentException("unknown op " + c.op);
      }
    }
  }

  /** Encoding schemes: W3C-DTF dates, DCMI periods, ISO 8601 durations. */
  public static final class EncodingSuite implements Suite {
    @Override
    public String name() {
      return "dublincore-encoding";
    }

    @Override
    public String subject() {
      return "EncodingSchemeUtils";
    }

    private static Precision precision(String p) {
      return Precision.valueOf(p);
    }

    private static String date(Date d) {
      return d == null ? null : Long.toString(d.getTime());
    }

    @Override
    public Out run(Case c) throws Exception {
      switch (c.op) {
        case "decode-date": {
          Date d = EncodingSchemeUtils.decodeDate(c.input);
          JsonObject o = new JsonObject();
          o.addProperty("millis", date(d));
          return Out.json(o);
        }
        case "decode-duration": {
          Long d = EncodingSchemeUtils.decodeDuration(c.input);
          JsonObject o = new JsonObject();
          o.addProperty("millis", d == null ? null : d.toString());
          return Out.json(o);
        }
        case "decode-period": {
          DCMIPeriod p = EncodingSchemeUtils.decodePeriod(c.input);
          JsonObject o = new JsonObject();
          if (p != null) {
            o.addProperty("start", date(p.getStart()));
            o.addProperty("end", date(p.getEnd()));
            o.addProperty("name", p.getName());
          }
          return Out.json(o);
        }
        case "decode-mandatory-period": {
          DCMIPeriod p = EncodingSchemeUtils.decodeMandatoryPeriod(c.input);
          JsonObject o = new JsonObject();
          o.addProperty("start", date(p.getStart()));
          o.addProperty("end", date(p.getEnd()));
          o.addProperty("name", p.getName());
          return Out.json(o);
        }
        case "encode-date": {
          JsonObject in = c.inputAsJson();
          Date d = new Date(in.get("millis").getAsLong());
          return Out.json(describe(EncodingSchemeUtils.encodeDate(d, precision(in.get("precision").getAsString()))));
        }
        case "encode-period": {
          JsonObject in = c.inputAsJson();
          DCMIPeriod p = new DCMIPeriod(
              in.has("start") ? new Date(in.get("start").getAsLong()) : null,
              in.has("end") ? new Date(in.get("end").getAsLong()) : null,
              in.has("name") ? in.get("name").getAsString() : null);
          return Out.json(describe(EncodingSchemeUtils.encodePeriod(p, precision(in.get("precision").getAsString()))));
        }
        case "encode-duration": {
          return Out.json(describe(EncodingSchemeUtils.encodeDuration(Long.parseLong(c.input.trim()))));
        }
        default:
          throw new IllegalArgumentException("unknown op " + c.op);
      }
    }
  }

  private static JsonArray metadataValues(List<MetadataValue<String>> l) {
    JsonArray a = new JsonArray();
    for (MetadataValue<String> v : l) {
      JsonObject o = new JsonObject();
      o.addProperty("value", v.getValue());
      o.addProperty("name", v.getName());
      o.addProperty("language", v.getLanguage());
      a.add(o);
    }
    return a;
  }

  private static <T> String opt(Optional<T> o) {
    return o.isPresent() ? o.get().toString() : null;
  }

  private static JsonArray strings(String[] values) {
    JsonArray a = new JsonArray();
    if (values != null) {
      for (String v : values) {
        a.add(v);
      }
    }
    return a;
  }

  /** The metadata services that extract mediapackage metadata from the episode catalog. */
  public static final class MetadataServiceSuite implements Suite {
    @Override
    public String name() {
      return "dublincore-metadata-service";
    }

    @Override
    public String subject() {
      return "StaticMetadataServiceDublinCoreImpl#getMetadata, DublinCoreCatalogService#getMetadata";
    }

    private static Workspace workspace(final String catalog) {
      return (Workspace) Proxy.newProxyInstance(Suites.class.getClassLoader(), new Class<?>[] {Workspace.class},
          (proxy, method, args) -> {
            if ("read".equals(method.getName())) {
              return new ByteArrayInputStream(catalog.getBytes(StandardCharsets.UTF_8));
            }
            return null;
          });
    }

    private static MediaPackage mediaPackage() throws Exception {
      String manifest = "<mediapackage xmlns=\"http://mediapackage.opencastproject.org\" id=\"10.0000/1\" "
          + "start=\"2007-12-05T13:40:00\" duration=\"1004400000\"><metadata>"
          + "<catalog id=\"catalog-1\" type=\"dublincore/episode\"><mimetype>text/xml</mimetype>"
          + "<url>http://localhost/dublincore.xml</url></catalog></metadata></mediapackage>";
      return MediaPackageBuilderFactory.newInstance().newMediaPackageBuilder()
          .loadFromXml(new ByteArrayInputStream(manifest.getBytes(StandardCharsets.UTF_8)));
    }

    @Override
    public Out run(Case c) throws Exception {
      switch (c.op) {
        case "static": {
          StaticMetadataServiceDublinCoreImpl service = new StaticMetadataServiceDublinCoreImpl();
          service.setWorkspace(workspace(c.input));
          StaticMetadata m = service.getMetadata(mediaPackage());
          JsonObject o = new JsonObject();
          o.addProperty("id", opt(m.getId()));
          o.addProperty("extent", opt(m.getExtent()));
          o.addProperty("language", opt(m.getLanguage()));
          o.addProperty("isPartOf", opt(m.getIsPartOf()));
          o.addProperty("replaces", opt(m.getReplaces()));
          o.addProperty("type", opt(m.getType()));
          o.addProperty("available", opt(m.getAvailable()));
          o.addProperty("temporalInstant", m.getTemporalInstant().isPresent()
              ? Long.toString(m.getTemporalInstant().get().getTime()) : null);
          o.addProperty("temporalDuration", opt(m.getTemporalDuration()));
          if (m.getTemporalPeriod().isPresent()) {
            Date[] p = m.getTemporalPeriod().get();
            o.addProperty("temporalPeriod", p[0].getTime() + "/" + p[1].getTime());
          }
          o.add("titles", metadataValues(m.getTitles()));
          o.add("subjects", metadataValues(m.getSubjects()));
          o.add("creators", metadataValues(m.getCreators()));
          o.add("publishers", metadataValues(m.getPublishers()));
          o.add("contributors", metadataValues(m.getContributors()));
          o.add("description", metadataValues(m.getDescription()));
          o.add("rightsHolders", metadataValues(m.getRightsHolders()));
          o.add("spatials", metadataValues(m.getSpatials()));
          o.add("accessRights", metadataValues(m.getAccessRights()));
          o.add("licenses", metadataValues(m.getLicenses()));
          return Out.json(o);
        }
        case "mediapackage-metadata": {
          DublinCoreCatalogService service = new DublinCoreCatalogService();
          service.setWorkspace(workspace(c.input));
          MediaPackageMetadata m = service.getMetadata(mediaPackage());
          JsonObject o = new JsonObject();
          o.addProperty("title", m.getTitle());
          o.addProperty("seriesIdentifier", m.getSeriesIdentifier());
          o.addProperty("license", m.getLicense());
          o.addProperty("language", m.getLanguage());
          o.addProperty("date", m.getDate() == null ? null : Long.toString(m.getDate().getTime()));
          o.add("creators", strings(m.getCreators()));
          o.add("contributors", strings(m.getContributors()));
          o.add("subjects", strings(m.getSubjects()));
          return Out.json(o);
        }
        default:
          throw new IllegalArgumentException("unknown op " + c.op);
      }
    }
  }
}
