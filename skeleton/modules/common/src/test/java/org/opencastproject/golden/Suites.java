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
import org.opencastproject.job.api.Job;
import org.opencastproject.job.api.JobImpl;
import org.opencastproject.job.api.JobParser;
import org.opencastproject.job.api.JaxbJob;
import org.opencastproject.mediapackage.MediaPackage;
import org.opencastproject.mediapackage.MediaPackageBuilderFactory;
import org.opencastproject.mediapackage.MediaPackageElement;
import org.opencastproject.mediapackage.MediaPackageElementBuilderFactory;
import org.opencastproject.mediapackage.MediaPackageElementFlavor;
import org.opencastproject.mediapackage.MediaPackageElementParser;
import org.opencastproject.mediapackage.MediaPackageParser;
import org.opencastproject.mediapackage.Track;
import org.opencastproject.mediapackage.identifier.IdImpl;
import org.opencastproject.security.api.AccessControlEntry;
import org.opencastproject.security.api.AccessControlList;
import org.opencastproject.security.api.AccessControlParser;
import org.opencastproject.security.api.AccessControlUtil;
import org.opencastproject.security.api.DefaultOrganization;
import org.opencastproject.security.api.JaxbOrganization;
import org.opencastproject.security.api.JaxbRole;
import org.opencastproject.security.api.JaxbUser;
import org.opencastproject.security.api.OrganizationParser;
import org.opencastproject.security.api.UserParser;
import org.opencastproject.util.Checksum;
import org.opencastproject.util.ChecksumType;
import org.opencastproject.util.DateTimeSupport;
import org.opencastproject.util.MimeType;
import org.opencastproject.util.MimeTypes;
import org.opencastproject.util.OsgiUtil;
import org.opencastproject.util.UrlSupport;
import org.opencastproject.util.XProperties;
import org.opencastproject.util.XmlSafeParser;
import org.opencastproject.util.XmlUtil;
import org.opencastproject.util.ZipUtil;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.w3c.dom.Document;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The L1 suites. Each one applies operations to classes of {@code common} whose behaviour must not change in the port.
 * The code is compiled against the reference build's classes by the recorder and against the ported classes by the
 * replay test, hence it uses the common API only.
 */
public final class Suites {

  private Suites() {
  }

  public static final List<Suite> ALL = Collections.unmodifiableList(Arrays.asList(
      new MediaPackageSuite(), new AclSuite(), new XmlSuite(), new UtilSuite(), new SecurityJaxbSuite(),
      new JobSuite(), new ZipSuite()));

  // ---------------------------------------------------------------------------------------------------------------

  private static JsonArray strings(String[] values) {
    JsonArray a = new JsonArray();
    if (values != null) {
      for (String v : values) {
        a.add(v);
      }
    }
    return a;
  }

  private static JsonObject describe(MediaPackageElement e) {
    JsonObject o = new JsonObject();
    o.addProperty("type", e.getElementType().toString());
    o.addProperty("id", e.getIdentifier());
    o.addProperty("flavor", e.getFlavor() == null ? null : e.getFlavor().toString());
    o.addProperty("uri", e.getURI() == null ? null : e.getURI().toString());
    o.addProperty("mimetype", e.getMimeType() == null ? null : e.getMimeType().toString());
    o.addProperty("description", e.getElementDescription());
    o.add("tags", strings(e.getTags()));
    o.addProperty("size", e.getSize());
    o.addProperty("checksum", e.getChecksum() == null ? null : e.getChecksum().toString());
    o.addProperty("reference", e.getReference() == null ? null : e.getReference().toString());
    if (e instanceof Track) {
      o.addProperty("duration", ((Track) e).getDuration());
      o.addProperty("live", ((Track) e).isLive());
    }
    return o;
  }

  // ---------------------------------------------------------------------------------------------------------------

  /** Media package parsing, serialization, builders and flavors. */
  public static final class MediaPackageSuite implements Suite {
    @Override
    public String name() {
      return "mediapackage";
    }

    @Override
    public String subject() {
      return "MediaPackageParser, MediaPackageElementParser, MediaPackageBuilder, MediaPackageElementFlavor";
    }

    @Override
    public Out run(Case c) throws Exception {
      switch (c.op) {
        case "roundtrip-xml": {
          MediaPackage mp = MediaPackageParser.getFromXml(c.input);
          return Out.xml(MediaPackageParser.getAsXml(mp));
        }
        case "to-json": {
          MediaPackage mp = MediaPackageParser.getFromXml(c.input);
          return Out.json(JsonParser.parseString(MediaPackageParser.getAsJSON(mp)));
        }
        case "summary": {
          MediaPackage mp = MediaPackageParser.getFromXml(c.input);
          JsonObject o = new JsonObject();
          o.addProperty("id", mp.getIdentifier() == null ? null : mp.getIdentifier().toString());
          o.addProperty("title", mp.getTitle());
          o.addProperty("series", mp.getSeries());
          o.addProperty("seriesTitle", mp.getSeriesTitle());
          o.addProperty("language", mp.getLanguage());
          o.addProperty("license", mp.getLicense());
          o.addProperty("date", mp.getDate() == null ? null : mp.getDate().getTime());
          o.addProperty("duration", mp.getDuration());
          o.add("creators", strings(mp.getCreators()));
          o.add("contributors", strings(mp.getContributors()));
          o.add("subjects", strings(mp.getSubjects()));
          JsonArray elements = new JsonArray();
          for (MediaPackageElement e : mp.getElements()) {
            elements.add(describe(e));
          }
          o.add("elements", elements);
          return Out.json(o);
        }
        case "array-xml": {
          MediaPackage mp = MediaPackageParser.getFromXml(c.input);
          List<MediaPackage> list = MediaPackageParser.getArrayFromXml(MediaPackageParser.getArrayAsXml(
              Arrays.asList(mp, mp)));
          JsonObject o = new JsonObject();
          o.addProperty("count", list.size());
          o.addProperty("first", MediaPackageParser.getAsXml(list.get(0)));
          return Out.json(o);
        }
        case "element-roundtrip": {
          MediaPackageElement e = MediaPackageElementParser.getFromXml(c.input);
          JsonObject o = describe(e);
          o.addProperty("xml", MediaPackageElementParser.getAsXml(e));
          return Out.json(o);
        }
        case "build": {
          JsonObject spec = c.inputAsJson();
          MediaPackage mp = MediaPackageBuilderFactory.newInstance().newMediaPackageBuilder()
              .createNew(new IdImpl(spec.get("id").getAsString()));
          if (spec.has("title")) {
            mp.setTitle(spec.get("title").getAsString());
          }
          if (spec.has("series")) {
            mp.setSeries(spec.get("series").getAsString());
          }
          if (spec.has("date")) {
            mp.setDate(new Date(spec.get("date").getAsLong()));
          }
          for (JsonElement el : spec.getAsJsonArray("elements")) {
            JsonObject s = el.getAsJsonObject();
            MediaPackageElement e = MediaPackageElementBuilderFactory.newInstance().newElementBuilder()
                .elementFromURI(new URI(s.get("uri").getAsString()),
                    MediaPackageElement.Type.valueOf(s.get("type").getAsString()),
                    MediaPackageElementFlavor.parseFlavor(s.get("flavor").getAsString()));
            e.setIdentifier(s.get("id").getAsString());
            if (s.has("mimetype")) {
              e.setMimeType(MimeTypes.parseMimeType(s.get("mimetype").getAsString()));
            }
            if (s.has("tags")) {
              for (JsonElement t : s.getAsJsonArray("tags")) {
                e.addTag(t.getAsString());
              }
            }
            if (s.has("checksum")) {
              e.setChecksum(Checksum.create(ChecksumType.DEFAULT_TYPE, s.get("checksum").getAsString()));
            }
            mp.add(e);
          }
          return Out.xml(MediaPackageParser.getAsXml(mp));
        }
        case "flavor": {
          JsonObject spec = c.inputAsJson();
          MediaPackageElementFlavor f = MediaPackageElementFlavor.parseFlavor(spec.get("flavor").getAsString());
          JsonObject o = new JsonObject();
          o.addProperty("string", f.toString());
          o.addProperty("type", f.getType());
          o.addProperty("subtype", f.getSubtype());
          JsonObject matches = new JsonObject();
          for (JsonElement other : spec.getAsJsonArray("matches")) {
            matches.addProperty(other.getAsString(),
                f.matches(MediaPackageElementFlavor.parseFlavor(other.getAsString())));
          }
          o.add("matches", matches);
          return Out.json(o);
        }
        default:
          throw new IllegalArgumentException("unknown op " + c.op);
      }
    }
  }

  // ---------------------------------------------------------------------------------------------------------------

  /** ACL parsing, serialization, merging and evaluation. */
  public static final class AclSuite implements Suite {
    @Override
    public String name() {
      return "acl";
    }

    @Override
    public String subject() {
      return "AccessControlParser, AccessControlList#merge / mergeActions, AccessControlUtil";
    }

    private static JsonObject aclToJson(AccessControlList acl) throws IOException {
      JsonObject o = new JsonObject();
      o.addProperty("valid", acl.isValid());
      JsonArray entries = new JsonArray();
      for (AccessControlEntry e : acl.getEntries()) {
        JsonObject eo = new JsonObject();
        eo.addProperty("role", e.getRole());
        eo.addProperty("action", e.getAction());
        eo.addProperty("allow", e.isAllow());
        entries.add(eo);
      }
      o.add("entries", entries);
      o.add("json", JsonParser.parseString(AccessControlParser.toJson(acl)));
      o.addProperty("xml", AccessControlParser.toXml(acl));
      return o;
    }

    @Override
    public Out run(Case c) throws Exception {
      switch (c.op) {
        case "parse": {
          AccessControlList acl = AccessControlParser.parseAcl(c.input);
          return Out.json(aclToJson(acl));
        }
        case "merge":
        case "merge-actions": {
          JsonObject spec = c.inputAsJson();
          AccessControlList a = AccessControlParser.parseAcl(spec.get("a").getAsString());
          AccessControlList b = AccessControlParser.parseAcl(spec.get("b").getAsString());
          return Out.json(aclToJson("merge".equals(c.op) ? a.merge(b) : a.mergeActions(b)));
        }
        case "authorized": {
          JsonObject spec = c.inputAsJson();
          AccessControlList acl = AccessControlParser.parseAcl(spec.get("acl").getAsString());
          DefaultOrganization org = new DefaultOrganization();
          Set<JaxbRole> roles = new HashSet<>();
          for (JsonElement r : spec.getAsJsonArray("roles")) {
            roles.add(new JaxbRole(r.getAsString(), org));
          }
          JaxbUser user = new JaxbUser("user", null, "Name", "u@example.org", "test", org, roles);
          JsonObject o = new JsonObject();
          for (JsonElement action : spec.getAsJsonArray("actions")) {
            o.addProperty(action.getAsString(),
                AccessControlUtil.isAuthorized(acl, user, org, action.getAsString()));
          }
          return Out.json(o);
        }
        case "checksum": {
          AccessControlList acl = AccessControlParser.parseAcl(c.input);
          return Out.text(AccessControlUtil.calculateChecksum(acl).toString());
        }
        default:
          throw new IllegalArgumentException("unknown op " + c.op);
      }
    }
  }

  // ---------------------------------------------------------------------------------------------------------------

  /** Safe XML parsing and serialization, used for Dublin Core catalogs and every other XML document. */
  public static final class XmlSuite implements Suite {
    @Override
    public String name() {
      return "xml-utils";
    }

    @Override
    public String subject() {
      return "XmlSafeParser#parse, XmlUtil#toXmlString / parseNs";
    }

    @Override
    public Out run(Case c) throws Exception {
      switch (c.op) {
        case "safe-parse": {
          Document d = XmlSafeParser.parse(new ByteArrayInputStream(c.input.getBytes(StandardCharsets.UTF_8)));
          JsonObject o = new JsonObject();
          o.addProperty("root", d.getDocumentElement().getNodeName());
          o.addProperty("namespace", d.getDocumentElement().getNamespaceURI());
          o.addProperty("xml", XmlUtil.toXmlString(d));
          return Out.json(o);
        }
        case "parse-ns": {
          Document d = XmlUtil.parseNs(c.input).fold(e -> {
            throw new IllegalStateException(e.getClass().getName() + ": " + e.getMessage(), e);
          }, doc -> doc);
          return Out.xml(XmlUtil.toXmlString(d));
        }
        default:
          throw new IllegalArgumentException("unknown op " + c.op);
      }
    }
  }

  // ---------------------------------------------------------------------------------------------------------------

  /** Small utilities: URL building, dates, mime types, checksums, property expansion, configuration helpers. */
  public static final class UtilSuite implements Suite {
    @Override
    public String name() {
      return "util";
    }

    @Override
    public String subject() {
      return "UrlSupport, DateTimeSupport, MimeTypes, ChecksumType / Checksum, XProperties, OsgiUtil";
    }

    @Override
    public Out run(Case c) throws Exception {
      switch (c.op) {
        case "url-concat": {
          List<String> parts = new ArrayList<>();
          for (JsonElement e : JsonParser.parseString(c.input).getAsJsonArray()) {
            parts.add(e.isJsonNull() ? null : e.getAsString());
          }
          return Out.text(UrlSupport.concat(parts.toArray(new String[0])));
        }
        case "url-double-separator":
          return Out.text(UrlSupport.removeDoubleSeparator(c.input));
        case "utc": {
          JsonObject spec = c.inputAsJson();
          JsonObject o = new JsonObject();
          if (spec.has("millis")) {
            String s = DateTimeSupport.toUTC(spec.get("millis").getAsLong());
            o.addProperty("toUTC", s);
            o.addProperty("roundtrip", DateTimeSupport.fromUTC(s));
          }
          if (spec.has("utc")) {
            o.addProperty("fromUTC", DateTimeSupport.fromUTC(spec.get("utc").getAsString()));
          }
          return Out.json(o);
        }
        case "human-readable-time":
          return Out.text(DateTimeSupport.humanReadableTime(Long.parseLong(c.input.trim())));
        case "mime-type": {
          JsonObject spec = c.inputAsJson();
          JsonObject o = new JsonObject();
          if (spec.has("parse")) {
            MimeType m = MimeTypes.parseMimeType(spec.get("parse").getAsString());
            o.addProperty("string", m.toString());
            o.addProperty("type", m.getType());
            o.addProperty("subtype", m.getSubtype());
            o.addProperty("suffix", m.getSuffix().orElse(null));
          }
          if (spec.has("suffix")) {
            o.addProperty("fromSuffix", MimeTypes.fromSuffix(spec.get("suffix").getAsString()).toString());
          }
          if (spec.has("fileName")) {
            o.addProperty("forFile", MimeTypes.getMimeType(spec.get("fileName").getAsString()));
          }
          return Out.json(o);
        }
        case "checksum": {
          JsonObject spec = c.inputAsJson();
          JsonObject o = new JsonObject();
          ChecksumType type = ChecksumType.fromString(spec.get("type").getAsString());
          o.addProperty("type", type.getName());
          Checksum sum = Checksum.create(type, spec.get("value").getAsString());
          o.addProperty("string", sum.toString());
          o.addProperty("parsed", Checksum.fromString(sum.toString()).equals(sum));
          return Out.json(o);
        }
        case "xproperties": {
          JsonObject spec = c.inputAsJson();
          XProperties p = new XProperties();
          for (Map.Entry<String, JsonElement> e : spec.entrySet()) {
            p.setProperty(e.getKey(), e.getValue().getAsString());
          }
          JsonObject o = new JsonObject();
          for (String key : new java.util.TreeSet<>(spec.keySet())) {
            String v = p.getProperty(key);
            o.addProperty(key, v);
          }
          return Out.json(o);
        }
        case "config": {
          JsonObject spec = c.inputAsJson();
          Map<String, Object> map = new HashMap<>();
          Hashtable<String, Object> dict = new Hashtable<>();
          for (Map.Entry<String, JsonElement> e : spec.getAsJsonObject("values").entrySet()) {
            map.put(e.getKey(), e.getValue().getAsString());
            dict.put(e.getKey(), e.getValue().getAsString());
          }
          String key = spec.get("key").getAsString();
          JsonObject o = new JsonObject();
          o.addProperty("optCfg", OsgiUtil.getOptCfg(map, key).orElse(null));
          o.addProperty("optCfgDict", OsgiUtil.getOptCfg((java.util.Dictionary) dict, key).orElse(null));
          o.addProperty("optInt", OsgiUtil.getOptCfgAsInt(map, key).map(Object::toString).orElse(null));
          o.addProperty("optDouble", OsgiUtil.getOptCfgAsDouble(map, key).map(Object::toString).orElse(null));
          o.addProperty("optBoolean", OsgiUtil.getOptCfgAsBoolean(map, key).map(Object::toString).orElse(null));
          JsonObject filtered = new JsonObject();
          new java.util.TreeMap<>(OsgiUtil.filterByPrefix(map, spec.get("prefix").getAsString()))
              .forEach(filtered::addProperty);
          o.add("filtered", filtered);
          return Out.json(o);
        }
        case "config-mandatory-int": {
          JsonObject spec = c.inputAsJson();
          Map<String, Object> map = new HashMap<>();
          for (Map.Entry<String, JsonElement> e : spec.getAsJsonObject("values").entrySet()) {
            map.put(e.getKey(), e.getValue().getAsString());
          }
          return Out.text(Integer.toString(OsgiUtil.getCfgAsInt(map, spec.get("key").getAsString())));
        }
        default:
          throw new IllegalArgumentException("unknown op " + c.op);
      }
    }
  }

  // ---------------------------------------------------------------------------------------------------------------

  /** JAXB (de)serialization of the security model. */
  public static final class SecurityJaxbSuite implements Suite {
    @Override
    public String name() {
      return "security-jaxb";
    }

    @Override
    public String subject() {
      return "OrganizationParser, UserParser (JAXB)";
    }

    @Override
    public Out run(Case c) throws Exception {
      switch (c.op) {
        case "organization": {
          JaxbOrganization org = JaxbOrganization.fromOrganization(OrganizationParser.fromXml(c.input));
          JsonObject o = new JsonObject();
          o.addProperty("id", org.getId());
          o.addProperty("name", org.getName());
          o.addProperty("adminRole", org.getAdminRole());
          o.addProperty("anonymousRole", org.getAnonymousRole());
          o.addProperty("servers", new java.util.TreeMap<>(org.getServers()).toString());
          o.addProperty("properties", new java.util.TreeMap<>(org.getProperties()).toString());
          o.addProperty("xml", OrganizationParser.toXml(org));
          return Out.json(o);
        }
        case "user": {
          org.opencastproject.security.api.User user = UserParser.fromXml(c.input);
          JsonObject o = new JsonObject();
          o.addProperty("username", user.getUsername());
          o.addProperty("provider", user.getProvider());
          o.addProperty("manageable", user.isManageable());
          o.addProperty("organization", user.getOrganization().getId());
          o.add("roles", strings(user.getRoles().stream().map(r -> r.getName()).sorted().toArray(String[]::new)));
          o.addProperty("xml", UserParser.toXml(user));
          return Out.json(o);
        }
        default:
          throw new IllegalArgumentException("unknown op " + c.op);
      }
    }
  }

  // ---------------------------------------------------------------------------------------------------------------

  /** JAXB (de)serialization of jobs. */
  public static final class JobSuite implements Suite {
    @Override
    public String name() {
      return "job";
    }

    @Override
    public String subject() {
      return "JobParser, JaxbJob, JobImpl";
    }

    private static Date date(JsonObject s, String key) {
      return s.has(key) ? new Date(s.get(key).getAsLong()) : null;
    }

    private static Long lng(JsonObject s, String key) {
      return s.has(key) ? s.get(key).getAsLong() : null;
    }

    private static JsonObject describe(Job job) {
      JsonObject o = new JsonObject();
      o.addProperty("id", job.getId());
      o.addProperty("creator", job.getCreator());
      o.addProperty("organization", job.getOrganization());
      o.addProperty("version", job.getVersion());
      o.addProperty("jobType", job.getJobType());
      o.addProperty("operation", job.getOperation());
      o.add("arguments", strings(job.getArguments().toArray(new String[0])));
      o.addProperty("status", job.getStatus() == null ? null : job.getStatus().toString());
      o.addProperty("createdHost", job.getCreatedHost());
      o.addProperty("processingHost", job.getProcessingHost());
      o.addProperty("dateCreated", job.getDateCreated() == null ? null : job.getDateCreated().getTime());
      o.addProperty("dateStarted", job.getDateStarted() == null ? null : job.getDateStarted().getTime());
      o.addProperty("dateCompleted", job.getDateCompleted() == null ? null : job.getDateCompleted().getTime());
      o.addProperty("queueTime", job.getQueueTime());
      o.addProperty("runTime", job.getRunTime());
      o.addProperty("payload", job.getPayload());
      o.addProperty("parentJobId", job.getParentJobId());
      o.addProperty("rootJobId", job.getRootJobId());
      o.addProperty("dispatchable", job.isDispatchable());
      o.addProperty("uri", job.getUri() == null ? null : job.getUri().toString());
      o.addProperty("load", job.getJobLoad());
      return o;
    }

    @Override
    public Out run(Case c) throws Exception {
      switch (c.op) {
        case "build-to-xml": {
          JsonObject s = c.inputAsJson();
          List<String> args = new ArrayList<>();
          if (s.has("arguments")) {
            for (JsonElement a : s.getAsJsonArray("arguments")) {
              args.add(a.getAsString());
            }
          }
          Job job = new JobImpl(s.get("id").getAsLong(), s.get("creator").getAsString(),
              s.get("organization").getAsString(), 0L, s.get("jobType").getAsString(),
              s.get("operation").getAsString(), args, Job.Status.valueOf(s.get("status").getAsString()),
              s.get("createdHost").getAsString(), s.has("processingHost") ? s.get("processingHost").getAsString() : null,
              date(s, "dateCreated"), date(s, "dateStarted"), date(s, "dateCompleted"), lng(s, "queueTime"),
              lng(s, "runTime"), s.has("payload") ? s.get("payload").getAsString() : null, lng(s, "parentJobId"),
              lng(s, "rootJobId"), s.has("dispatchable") && s.get("dispatchable").getAsBoolean(),
              s.has("uri") ? new URI(s.get("uri").getAsString()) : null,
              s.has("load") ? s.get("load").getAsFloat() : null);
          String xml = JobParser.toXml(new JaxbJob(job));
          JsonObject o = new JsonObject();
          o.addProperty("xml", xml);
          o.add("parsed", describe(JobParser.parseJob(xml)));
          return Out.json(o);
        }
        case "parse": {
          Job job = JobParser.parseJob(c.input);
          JsonObject o = describe(job);
          o.addProperty("xml", JobParser.toXml(new JaxbJob(job)));
          return Out.json(o);
        }
        case "parse-list": {
          JsonArray a = new JsonArray();
          for (JaxbJob job : JobParser.parseJobList(c.input).getJobs()) {
            a.add(describe(job.toJob()));
          }
          return Out.json(a);
        }
        default:
          throw new IllegalArgumentException("unknown op " + c.op);
      }
    }
  }

  // ---------------------------------------------------------------------------------------------------------------

  /** Zip creation and extraction (TrueZIP in the reference, the JDK in the port). */
  public static final class ZipSuite implements Suite {
    @Override
    public String name() {
      return "zip";
    }

    @Override
    public String subject() {
      return "ZipUtil#zip / unzip";
    }

    private static List<String> tree(Path root) throws IOException {
      try (Stream<Path> s = Files.walk(root)) {
        return s.filter(p -> !p.equals(root)).map(p -> {
          String rel = root.relativize(p).toString().replace(File.separatorChar, '/');
          try {
            return Files.isDirectory(p) ? rel + "/" : rel + " " + new String(Files.readAllBytes(p),
                StandardCharsets.UTF_8);
          } catch (IOException e) {
            throw new IllegalStateException(e);
          }
        }).sorted().collect(Collectors.toList());
      }
    }

    private static void delete(Path root) throws IOException {
      try (Stream<Path> s = Files.walk(root)) {
        s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
      }
    }

    @Override
    public Out run(Case c) throws Exception {
      Path tmp = Files.createTempDirectory("golden-zip");
      try {
        switch (c.op) {
          case "zip-and-unzip": {
            JsonObject spec = c.inputAsJson();
            Path src = Files.createDirectories(tmp.resolve("src"));
            for (Map.Entry<String, JsonElement> e : spec.getAsJsonObject("files").entrySet()) {
              Path f = src.resolve(e.getKey());
              Files.createDirectories(f.getParent());
              Files.write(f, e.getValue().getAsString().getBytes(StandardCharsets.UTF_8));
            }
            if (spec.has("emptyDirs")) {
              for (JsonElement d : spec.getAsJsonArray("emptyDirs")) {
                Files.createDirectories(src.resolve(d.getAsString()));
              }
            }
            File[] top = src.toFile().listFiles();
            Arrays.sort(top);
            File zip = tmp.resolve(spec.has("zipName") ? spec.get("zipName").getAsString() : "out.zip").toFile();
            ZipUtil.zip(top, zip, spec.get("recursive").getAsBoolean(), spec.get("level").getAsInt());
            JsonObject o = new JsonObject();
            List<String> entries = new ArrayList<>();
            try (ZipFile z = new ZipFile(zip)) {
              z.stream().forEach((ZipEntry e) -> entries.add(e.getName() + " " + (e.isDirectory() ? "dir" : e.getSize())));
            }
            Collections.sort(entries);
            o.add("entries", strings(entries.toArray(new String[0])));
            Path out = tmp.resolve("out");
            ZipUtil.unzip(zip, out.toFile());
            o.add("extracted", strings(tree(out).toArray(new String[0])));
            return Out.json(o);
          }
          case "zip-bad-destination": {
            Path src = Files.createDirectories(tmp.resolve("src"));
            Files.write(src.resolve("a.txt"), "a".getBytes(StandardCharsets.UTF_8));
            ZipUtil.zip(new File[] {src.resolve("a.txt").toFile()}, tmp.resolve(c.input.trim()).toFile(), true, 5);
            return Out.text("created");
          }
          case "unzip-not-a-zip":
          case "unzip-wrong-suffix": {
            Path f = tmp.resolve(c.input.trim());
            Files.write(f, "this is not a zip".getBytes(StandardCharsets.UTF_8));
            ZipUtil.unzip(f.toFile(), tmp.resolve("out").toFile());
            return Out.text("extracted");
          }
          case "unzip-missing": {
            ZipUtil.unzip(tmp.resolve("missing.zip").toFile(), tmp.resolve("out").toFile());
            return Out.text("extracted");
          }
          default:
            throw new IllegalArgumentException("unknown op " + c.op);
        }
      } catch (Exception e) {
        // the temporary directory name must not leak into the message
        String m = e.getMessage();
        if (m != null) {
          m = m.replace(tmp.toRealPath().toString(), "<tmp>").replace(tmp.toString(), "<tmp>");
        }
        // TrueZIP replaces the exception by one about a file that is not an archive, when it is unmounted after a
        // failure; its message is of no interest
        boolean ignoreMessage = "zip-bad-destination".equals(c.op) || "unzip-wrong-suffix".equals(c.op);
        return Out.exception(e.getClass().getName(), ignoreMessage ? null : m);
      } finally {
        delete(tmp);
      }
    }
  }
}
