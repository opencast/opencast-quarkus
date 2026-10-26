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
import org.opencastproject.mediapackage.MediaPackageElementFlavor;
import org.opencastproject.mediapackage.Track;
import org.opencastproject.mediapackage.track.AudioStreamImpl;
import org.opencastproject.mediapackage.track.TrackImpl;
import org.opencastproject.mediapackage.track.VideoStreamImpl;
import org.opencastproject.smil.api.SmilResponse;
import org.opencastproject.smil.api.SmilService;
import org.opencastproject.smil.entity.api.Smil;
import org.opencastproject.smil.entity.api.SmilMeta;
import org.opencastproject.smil.entity.api.SmilObject;
import org.opencastproject.smil.entity.media.api.SmilMediaObject;
import org.opencastproject.smil.entity.media.container.api.SmilMediaContainer;
import org.opencastproject.smil.entity.media.element.api.SmilMediaElement;
import org.opencastproject.smil.entity.media.param.api.SmilMediaParam;
import org.opencastproject.smil.entity.media.param.api.SmilMediaParamGroup;
import org.opencastproject.smil.impl.SmilServiceImpl;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The L1 suites of smil-impl: parsing and serialisation of SMIL documents (the format that appears in mediapackages
 * and is exchanged between composer, videoeditor and ingest) and the generation through {@link SmilService}. Compiled
 * against the reference build's classes by the recorder and against the ported classes by the replay test, so it uses
 * the public API only.
 */
public final class Suites {

  private Suites() {
  }

  public static final List<Suite> ALL = Collections.unmodifiableList(Arrays.asList(
      new ParseSuite(), new BuildSuite()));

  private static JsonObject describeMedia(SmilMediaObject m) throws Exception {
    JsonObject o = new JsonObject();
    o.addProperty("id", m.getId());
    if (m instanceof SmilMediaContainer) {
      SmilMediaContainer c = (SmilMediaContainer) m;
      o.addProperty("container", c.getContainerType().toString());
      JsonArray children = new JsonArray();
      for (SmilMediaObject child : c.getElements()) {
        children.add(describeMedia(child));
      }
      o.add("elements", children);
    } else {
      SmilMediaElement e = (SmilMediaElement) m;
      o.addProperty("mediaType", e.getMediaType().toString());
      o.addProperty("src", e.getSrc() == null ? null : e.getSrc().toString());
      o.addProperty("paramGroup", e.getParamGroup());
      o.addProperty("clipBegin", e.getClipBegin());
      o.addProperty("clipEnd", e.getClipEnd());
      o.addProperty("clipBeginMS", e.getClipBeginMS());
      o.addProperty("clipEndMS", e.getClipEndMS());
    }
    return o;
  }

  private static JsonObject describe(Smil smil) throws Exception {
    JsonObject o = new JsonObject();
    o.addProperty("id", smil.getId());
    JsonArray metas = new JsonArray();
    for (SmilMeta meta : smil.getHead().getMetas()) {
      JsonObject m = new JsonObject();
      m.addProperty("name", meta.getName());
      m.addProperty("content", meta.getContent());
      metas.add(m);
    }
    o.add("metas", metas);
    JsonArray groups = new JsonArray();
    for (SmilMediaParamGroup g : smil.getHead().getParamGroups()) {
      JsonObject go = new JsonObject();
      go.addProperty("id", g.getId());
      JsonArray params = new JsonArray();
      for (SmilMediaParam p : g.getParams()) {
        JsonObject po = new JsonObject();
        po.addProperty("name", p.getName());
        po.addProperty("value", p.getValue());
        params.add(po);
      }
      go.add("params", params);
      groups.add(go);
    }
    o.add("paramGroups", groups);
    JsonArray body = new JsonArray();
    for (SmilMediaObject m : smil.getBody().getMediaElements()) {
      body.add(describeMedia(m));
    }
    o.add("body", body);
    return o;
  }

  /** Parsing of SMIL documents: the document is read, written again and described. */
  public static final class ParseSuite implements Suite {
    @Override
    public String name() {
      return "smil-parse";
    }

    @Override
    public String subject() {
      return "SmilServiceImpl#fromXml, SmilResponse#toXml, Smil#toXML, Smil#get";
    }

    @Override
    public Out run(Case c) throws Exception {
      SmilService service = new SmilServiceImpl();
      switch (c.op) {
        case "roundtrip":
          return Out.xml(service.fromXml(c.input).toXml());
        case "smil-toxml":
          return Out.xml(service.fromXml(c.input).getSmil().toXML());
        case "describe":
          return Out.json(describe(service.fromXml(c.input).getSmil()));
        case "get": {
          // input: the document, first line the id of the element to look up
          int nl = c.input.indexOf('\n');
          SmilObject o = service.fromXml(c.input.substring(nl + 1)).getSmil().get(c.input.substring(0, nl));
          JsonObject r = new JsonObject();
          r.addProperty("id", o.getId());
          r.addProperty("type", o.getClass().getSimpleName());
          return Out.json(r);
        }
        default:
          throw new IllegalArgumentException("unknown op " + c.op);
      }
    }
  }

  private static Track track(JsonObject t) throws Exception {
    TrackImpl track = new TrackImpl();
    track.setIdentifier(t.get("id").getAsString());
    String[] flavor = t.get("flavor").getAsString().split("/");
    track.setFlavor(new MediaPackageElementFlavor(flavor[0], flavor[1]));
    track.setURI(new URI(t.get("uri").getAsString()));
    String kind = t.get("kind").getAsString();
    if (kind.contains("video")) {
      track.addStream(new VideoStreamImpl());
    }
    if (kind.contains("audio")) {
      track.addStream(new AudioStreamImpl());
    }
    track.setDuration(t.get("duration").getAsLong());
    return track;
  }

  /**
   * Generation of SMIL documents: a sequence of service calls (input: {@code {"steps": [...]}}, a step refers to the
   * entity of an earlier step by its index) and the resulting document. Generated ids are numbered in the order of
   * their appearance by the replay.
   */
  public static final class BuildSuite implements Suite {
    @Override
    public String name() {
      return "smil-build";
    }

    @Override
    public String subject() {
      return "SmilServiceImpl#createNewSmil, addParallel, addSequence, addClip, addClips, addMeta, removeSmilElement";
    }

    @Override
    public Out run(Case c) throws Exception {
      SmilService service = new SmilServiceImpl();
      JsonArray steps = c.inputAsJson().getAsJsonArray("steps");
      List<SmilResponse> responses = new ArrayList<>();
      Smil smil = null;
      SmilResponse last = null;
      for (JsonElement e : steps) {
        JsonObject s = e.getAsJsonObject();
        String parent = parent(s, responses);
        switch (s.get("do").getAsString()) {
          case "create":
            last = s.has("mediaPackage")
                ? service.createNewSmil(org.opencastproject.mediapackage.MediaPackageBuilderFactory.newInstance()
                    .newMediaPackageBuilder().createNew(new org.opencastproject.mediapackage.identifier.IdImpl(
                        s.get("mediaPackage").getAsString())))
                : service.createNewSmil();
            break;
          case "par":
            last = parent == null ? service.addParallel(smil) : service.addParallel(smil, parent);
            break;
          case "seq":
            last = parent == null ? service.addSequence(smil) : service.addSequence(smil, parent);
            break;
          case "clip": {
            Track t = track(s.getAsJsonObject("track"));
            long start = s.get("start").getAsLong();
            long duration = s.get("duration").getAsLong();
            last = s.has("paramGroup")
                ? service.addClip(smil, parent, t, start, duration, paramGroup(s, responses))
                : service.addClip(smil, parent, t, start, duration);
            break;
          }
          case "clips": {
            JsonArray ts = s.getAsJsonArray("tracks");
            Track[] tracks = new Track[ts.size()];
            for (int i = 0; i < tracks.length; i++) {
              tracks[i] = track(ts.get(i).getAsJsonObject());
            }
            last = service.addClips(smil, parent, tracks, s.get("start").getAsLong(), s.get("duration").getAsLong());
            break;
          }
          case "meta":
            last = service.addMeta(smil, s.get("name").getAsString(), s.get("content").getAsString());
            break;
          case "remove":
            last = service.removeSmilElement(smil, s.has("id") ? s.get("id").getAsString() : idOf(s, responses));
            break;
          default:
            throw new IllegalArgumentException("unknown step " + s);
        }
        responses.add(last);
        smil = last.getSmil();
      }
      return Out.xml(last.toXml());
    }

    private static String idOf(JsonObject step, List<SmilResponse> responses) throws Exception {
      return responses.get(step.get("ref").getAsInt()).getEntity().getId();
    }

    private static String parent(JsonObject step, List<SmilResponse> responses) throws Exception {
      if (step.has("parentId")) {
        return step.get("parentId").getAsString();
      }
      return step.has("parent") ? responses.get(step.get("parent").getAsInt()).getEntity().getId() : null;
    }

    /** The id of the param group created by an earlier clip step (the first entity that is a param group). */
    private static String paramGroup(JsonObject step, List<SmilResponse> responses) throws Exception {
      for (SmilObject o : responses.get(step.get("paramGroup").getAsInt()).getEntities()) {
        if (o instanceof SmilMediaParamGroup) {
          return o.getId();
        }
      }
      throw new IllegalStateException("no param group in step " + step.get("paramGroup"));
    }
  }
}
