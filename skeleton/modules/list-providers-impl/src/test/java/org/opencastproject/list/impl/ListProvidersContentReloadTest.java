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

package org.opencastproject.list.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.content.ContentChange;
import org.opencastproject.content.ContentSources;
import org.opencastproject.list.api.ListProvidersService;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;

import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Map;

/**
 * Content reload for list providers (ADR-0004): property files of the {@code listproviders} content type reach the
 * service through {@link ContentChange} events, at startup and on refresh.
 */
@QuarkusTest
@WithTestResource(ListProvidersContentReloadTest.Content.class)
class ListProvidersContentReloadTest {

  public static class Content implements QuarkusTestResourceLifecycleManager {
    @Override
    public Map<String, String> start() {
      Path root = Path.of("target", "list-content").toAbsolutePath();
      try {
        Path dir = root.resolve("listproviders");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("colors.properties"),
            "list.name=COLORS\nlist.default=red\nlist.translatable=true\nred=Red\nblue=Blue\n");
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
      return Map.of("opencast.content.root", root.toString());
    }

    @Override
    public void stop() {
    }
  }

  @Inject
  ListProvidersService service;

  @Inject
  ContentSources sources;

  @Inject
  Event<ContentChange> events;

  Path dir() {
    return Path.of("target", "list-content", "listproviders").toAbsolutePath();
  }

  @Test
  void addChangeRemoveReachTheService() throws Exception {
    // loaded at startup through the same events
    assertTrue(service.hasProvider("COLORS"));
    assertEquals("red", service.getDefault("COLORS"));
    assertTrue(service.isTranslatable("COLORS"));
    assertEquals("Blue", service.getList("COLORS", null, false).get("blue"));

    // added
    Files.writeString(dir().resolve("sizes.properties"), "list.name=SIZES\nsmall=S\n");
    assertEquals(1, sources.refresh("listproviders"));
    assertTrue(service.hasProvider("SIZES"));

    // changed: new values, and a renamed list replaces the old name
    Path colors = dir().resolve("colors.properties");
    Files.writeString(colors, "list.name=HUES\ngreen=Green\n");
    Files.setLastModifiedTime(colors, FileTime.fromMillis(System.currentTimeMillis() + 5000));
    assertEquals(1, sources.refresh("listproviders"));
    assertFalse(service.hasProvider("COLORS"));
    assertEquals(Map.of("green", "Green"), service.getList("HUES", null, false));

    // removed
    Files.delete(dir().resolve("sizes.properties"));
    assertEquals(1, sources.refresh("listproviders"));
    assertFalse(service.hasProvider("SIZES"));

    // an event for another content type is ignored
    events.fire(new ContentChange("workflows", "sizes.properties", ContentChange.Kind.ADDED));
    assertFalse(service.hasProvider("SIZES"));
  }
}
