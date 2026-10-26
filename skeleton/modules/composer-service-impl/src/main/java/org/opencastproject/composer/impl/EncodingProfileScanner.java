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

package org.opencastproject.composer.impl;

import org.opencastproject.composer.api.EncodingProfile;
import org.opencastproject.composer.api.EncodingProfile.MediaType;
import org.opencastproject.composer.api.EncodingProfileImpl;
import org.opencastproject.content.ContentChange;
import org.opencastproject.content.ContentEntry;
import org.opencastproject.content.ContentSources;
import org.opencastproject.util.ConfigurationException;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * This manager class tries to read encoding profiles from the classpath.
 */
@ApplicationScoped
public class EncodingProfileScanner {

  /** Prefix for encoding profile property keys **/
  private static final String PROP_PREFIX = "profile.";

  /* Property names */
  private static final String PROP_NAME = ".name";
  private static final String PROP_APPLICABLE = ".input";
  private static final String PROP_OUTPUT = ".output";
  private static final String PROP_SUFFIX = ".suffix";
  private static final String PROP_JOBLOAD = ".jobload";

  /** The content type of the encoding profile property files (ADR-0004), formerly {@code etc/encoding} */
  public static final String CONTENT_TYPE = "encoding";

  @Inject
  ContentSources contentSources;

  /** The profiles map; guarded by {@code this} */
  private final Map<String, EncodingProfile> profiles = new HashMap<>();

  /** Content ids of the files that could not be read, with the reason */
  private final Map<String, String> failures = new java.util.TreeMap<>();

  /** The logging instance */
  private static final Logger logger = LoggerFactory.getLogger(EncodingProfileScanner.class);

  /**
   * Returns the list of profiles.
   *
   * @return the profile definitions
   */
  public synchronized Map<String, EncodingProfile> getProfiles() {
    return profiles;
  }

  /**
   * Returns the encoding profile for the given identifier or <code>null</code> if no such profile has been configured.
   *
   * @param id
   *          the profile identifier
   * @return the profile
   */
  public synchronized EncodingProfile getProfile(String id) {
    return profiles.get(id);
  }

  /**
   * Reads the profiles from the given set of properties.
   *
   * @param artifact
   *          the properties file
   * @return the profiles found in the properties
   */
  Map<String, EncodingProfile> loadFromProperties(File artifact) throws IOException {
    try (InputStream in = new FileInputStream(artifact)) {
      return loadFromProperties(in, artifact);
    }
  }

  /**
   * Reads the profiles from the given stream of properties.
   *
   * @param in
   *          the properties
   * @param artifact
   *          identifies where the profiles come from, becomes the source of each profile
   */
  Map<String, EncodingProfile> loadFromProperties(InputStream in, Object artifact) throws IOException {
    // Format name
    Properties properties = new Properties();
    try (InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
      properties.load(reader);
    }

    // Find list of formats in properties
    List<String> profileNames = new ArrayList<>();
    for (Object fullKey : properties.keySet()) {
      String key = fullKey.toString();
      if (key.startsWith(PROP_PREFIX) && key.endsWith(PROP_NAME)) {
        int separatorLocation = fullKey.toString().lastIndexOf('.');
        key = key.substring(PROP_PREFIX.length(), separatorLocation);
        if (!profileNames.contains(key)) {
          profileNames.add(key);
        } else {
          throw new ConfigurationException("Found duplicate definition for encoding profile '" + key + "'");
        }
      }
    }

    // Load the formats
    Map<String, EncodingProfile> profiles = new HashMap<>();
    for (String profileId : profileNames) {
      logger.debug("Enabling media format " + profileId);
      EncodingProfile profile = loadProfile(profileId, properties, artifact);
      profiles.put(profileId, profile);
    }

    return profiles;
  }

  /**
   * Reads the profile from the given properties
   *
   * @param profile
   * @param properties
   * @param artifact
   * @return the loaded profile or null if profile
   * @throws RuntimeException
   */
  private EncodingProfile loadProfile(String profile, Properties properties, Object artifact)
          throws ConfigurationException {
    List<String> defaultProperties = new ArrayList<>(10);

    String name = getDefaultProperty(profile, PROP_NAME, properties, defaultProperties);
    if (StringUtils.isBlank(name)) {
      throw new ConfigurationException("Distribution profile '" + profile + "' is missing a name (" + PROP_NAME + ").");
    }

    EncodingProfileImpl df = new EncodingProfileImpl(profile, name, artifact);

    // Output Type
    String type = getDefaultProperty(profile, PROP_OUTPUT, properties, defaultProperties);
    if (StringUtils.isBlank(type)) {
      throw new ConfigurationException("Output type (" + PROP_OUTPUT + ") of profile '" + profile + "' is missing");
    }
    try {
      df.setOutputType(MediaType.parseString(StringUtils.trimToEmpty(type)));
    } catch (IllegalArgumentException e) {
      throw new ConfigurationException("Output type (" + PROP_OUTPUT + ") '" + type + "' of profile '" + profile
              + "' is unknown");
    }

    //Suffixes with tags?
    List<String> tags = getTags(profile, properties, defaultProperties);
    if (tags.size() > 0) {
      for (String tag : tags) {
        String prop = PROP_SUFFIX + "." + tag;
        String suffixObj = getDefaultProperty(profile, prop, properties, defaultProperties);
        df.setSuffix(tag, StringUtils.trim(suffixObj));
      }
    } else {
      // Suffix old stile, without tags
      String suffixObj = getDefaultProperty(profile, PROP_SUFFIX, properties, defaultProperties);
      if (StringUtils.isBlank(suffixObj)) {
        throw new ConfigurationException("Suffix (" + PROP_SUFFIX + ") of profile '" + profile + "' is missing");
      }
      df.setSuffix(StringUtils.trim(suffixObj));
    }

    // Applicable to the following track categories
    String applicableObj = getDefaultProperty(profile, PROP_APPLICABLE, properties, defaultProperties);
    if (StringUtils.isBlank(applicableObj)) {
      throw new ConfigurationException("Input type (" + PROP_APPLICABLE + ") of profile '" + profile + "' is missing");
    }
    df.setApplicableType(MediaType.parseString(StringUtils.trimToEmpty(applicableObj)));

    String jobLoad = getDefaultProperty(profile, PROP_JOBLOAD, properties, defaultProperties);
    if (!StringUtils.isBlank(jobLoad)) {
      df.setJobLoad(Float.valueOf(jobLoad));
      logger.debug("Setting job load for profile {} to {}", profile, jobLoad);
    }

    // Look for extensions
    String extensionKey = PROP_PREFIX + profile + ".";
    for (Map.Entry<Object, Object> entry : properties.entrySet()) {
      String key = entry.getKey().toString();
      if (key.startsWith(extensionKey) && !defaultProperties.contains(key)) {
        String k = key.substring(extensionKey.length());
        String v = StringUtils.trimToEmpty(entry.getValue().toString());
        df.addExtension(k, v);
      }
    }

    return df;
  }

  /**
   * Returns the default property and registers the property key in the list.
   *
   * @param profile
   *          the profile identifier
   * @param keySuffix
   *          the key suffix, like ".name"
   * @param properties
   *          the properties
   * @param list
   *          the list of default property keys
   * @return the property value or <code>null</code>
   */
  private static String getDefaultProperty(String profile, String keySuffix, Properties properties, List<String> list) {
    String key = PROP_PREFIX + profile + keySuffix;
    list.add(key);
    return StringUtils.trimToNull(properties.getProperty(key));
  }

  /**
   * Get any tags that might follow the PROP_SUFFIX
   * @param profile
   *          the profile identifier
   * @param properties
   *          the properties
   * @param list
   *          the list of default property keys
   * @return A list of tags for output files
   */

  private static List<String> getTags(String profile, Properties properties, List<String> list) {
    Set<Object> keys = properties.keySet();
    String key = PROP_PREFIX + profile + PROP_SUFFIX;

    ArrayList<String> tags = new ArrayList<>();
    for (Object o : keys) {
      String k = o.toString();
      if (k.startsWith(key)) {
        if (k.substring(key.length()).length() > 0) {
          list.add(k);
          tags.add(k.substring(key.length() + 1));
        }
      }
    }
    return tags;
  }

  void onChange(@Observes ContentChange change) {
    if (!CONTENT_TYPE.equals(change.type())) {
      return;
    }
    switch (change.kind()) {
      case REMOVED -> uninstall(change.id());
      case ADDED, CHANGED -> {
        uninstall(change.id());
        install(change.id());
      }
    }
  }

  /** Reads the entry and registers its profiles; a file that cannot be read is logged and skipped. */
  private void install(String id) {
    logger.info("Registering encoding profiles from {}", id);
    try {
      ContentEntry entry = contentSources.require(CONTENT_TYPE).get(id)
          .orElseThrow(() -> new IOException("entry vanished"));
      Map<String, EncodingProfile> profileMap;
      try (InputStream in = entry.open()) {
        profileMap = loadFromProperties(in, id);
      }
      install(profileMap);
      synchronized (this) {
        failures.remove(id);
      }
    } catch (Exception e) {
      logger.error("Encoding profiles could not be read from {}: {}", id, e.getMessage());
      synchronized (this) {
        failures.put(id, e.getMessage());
      }
    }
  }

  private synchronized void install(Map<String, EncodingProfile> profileMap) {
    for (Map.Entry<String, EncodingProfile> entry : profileMap.entrySet()) {
      EncodingProfile profile = entry.getValue();
      logger.info("Installed profile {} (load {})", profile.getIdentifier(), profile.getJobLoad());
      profiles.put(entry.getKey(), profile);
    }
  }

  /** Registers the profiles of a file, for tests and tools that have a file at hand. */
  void install(File artifact) throws IOException {
    install(loadFromProperties(artifact));
  }

  private synchronized void uninstall(String id) {
    failures.remove(id);
    for (Iterator<EncodingProfile> iter = profiles.values().iterator(); iter.hasNext();) {
      EncodingProfile profile = iter.next();
      if (id.equals(profile.getSource())) {
        logger.info("Uninstalling profile {}", profile.getIdentifier());
        iter.remove();
      }
    }
  }

  /** Content ids of the encoding files that could not be read, with the reason. */
  public synchronized Map<String, String> failures() {
    return new java.util.TreeMap<>(failures);
  }

}
