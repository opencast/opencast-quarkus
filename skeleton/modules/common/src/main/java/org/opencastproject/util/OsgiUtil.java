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

package org.opencastproject.util;

import org.opencastproject.util.data.functions.Strings;

import org.apache.commons.lang3.StringUtils;

import java.util.Dictionary;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * General purpose helpers to read typed values from configuration dictionaries and maps. The OSGi specific parts
 * (component and bundle context access, servlet registration) are gone; configuration is read through
 * {@code @ConfigMapping} interfaces (ADR-0004), these helpers remain for code that still receives a property map.
 */
public final class OsgiUtil {

  private OsgiUtil() {
  }

  /**
   * Get a mandatory, non-blank value from a dictionary.
   *
   * @throws org.opencastproject.util.ConfigurationException
   *           key does not exist or its value is blank
   */
  public static String getCfg(Dictionary d, String key) throws ConfigurationException {
    return getCfg(d::get, key);
  }

  /**
   * Get a mandatory, non-blank value from a configuration map.
   *
   * @throws org.opencastproject.util.ConfigurationException
   *           key does not exist or its value is blank
   */
  public static String getCfg(Map<String, ?> properties, String key) throws ConfigurationException {
    return getCfg(properties::get, key);
  }

  private static String getCfg(Function<String, ?> getter, String key) throws ConfigurationException {
    Object p = getter.apply(key);
    if (p == null) {
      throw new ConfigurationException("Configuration property " + key + " does not exist");
    }
    String ps = p.toString();
    if (StringUtils.isBlank(ps)) {
      throw new ConfigurationException("Configuration property " + key + " is blank");
    }
    return StringUtils.trimToEmpty(ps);
  }

  /** Get a value from a dictionary. Return none if the key does either not exist or the value is blank. */
  public static Optional<String> getOptCfg(Dictionary d, String key) {
    return getOptCfg(d::get, key);
  }

  /** Get a value from a configuration map. Return none if the key does either not exist or the value is blank. */
  public static Optional<String> getOptCfg(Map<String, ?> properties, String key) {
    return getOptCfg(properties::get, key);
  }

  private static Optional<String> getOptCfg(Function<String, ?> getter, String key) {
    return Optional.ofNullable(getter.apply(key))
        .map(Object::toString)
        .flatMap(Strings::trimToNone);
  }

  /** Get a value from a dictionary. Return none if the key does either not exist or the value is blank. */
  public static Optional<Integer> getOptCfgAsInt(Dictionary d, String key) {
    return getOptCfgAsInt(d::get, key);
  }

  /** Get a value from a configuration map. Return none if the key does either not exist or the value is blank. */
  public static Optional<Integer> getOptCfgAsInt(Map<String, ?> properties, String key) {
    return getOptCfgAsInt(properties::get, key);
  }

  private static Optional<Integer> getOptCfgAsInt(Function<String, ?> getter, String key) {
    return Optional.ofNullable(getter.apply(key))
        .map(Object::toString)
        .flatMap(Strings::trimToNone)
        .flatMap(s -> {
          try {
            return Optional.of(Integer.parseInt(s));
          } catch (NumberFormatException e) {
            return Optional.empty();
          }
        });
  }

  /** Get a value from a dictionary. Return none if the key does either not exist or the value is blank. */
  public static Optional<Double> getOptCfgAsDouble(Dictionary d, String key) {
    return getOptCfgAsDouble(d::get, key);
  }

  /** Get a value from a configuration map. Return none if the key does either not exist or the value is blank. */
  public static Optional<Double> getOptCfgAsDouble(Map<String, ?> properties, String key) {
    return getOptCfgAsDouble(properties::get, key);
  }

  private static Optional<Double> getOptCfgAsDouble(Function<String, ?> getter, String key) {
    return Optional.ofNullable(getter.apply(key))
        .map(Object::toString)
        .flatMap(Strings::trimToNone)
        .flatMap(s -> {
          try {
            return Optional.of(Double.parseDouble(s));
          } catch (NumberFormatException e) {
            return Optional.empty();
          }
        });
  }

  /**
   * Filter a dictionary by key prefix. For example the following map
   * <code>{w.p.key1: "value1", w.p.key2: "value2", x: "1"}</code> filtered by <code>filterByPrefix(d, "w.p.")</code>
   * returns <code>{key1: "value1", key2: "value"}</code>.
   */
  public static Map<String, String> filterByPrefix(Dictionary d, String prefix) {
    final Map<String, String> filtered = new HashMap<>();
    final int prefixLength = prefix.length();
    final Enumeration keys = d.keys();
    while (keys.hasMoreElements()) {
      final String key = keys.nextElement().toString();
      if (key.startsWith(prefix)) {
        filtered.put(key.substring(prefixLength), d.get(key).toString());
      }
    }
    return filtered;
  }

  /**
   * Filter a configuration map by key prefix. For example the following map
   * <code>{w.p.key1: "value1", w.p.key2: "value2", x: "1"}</code> filtered by
   * <code>filterByPrefix(properties, "w.p.")</code> returns <code>{key1: "value1", key2: "value"}</code>.
   */
  public static Map<String, String> filterByPrefix(Map<String, ?> properties, String prefix) {
    final Map<String, String> filtered = new HashMap<>();
    final int prefixLength = prefix.length();
    for (final String key : properties.keySet()) {
      if (key.startsWith(prefix)) {
        filtered.put(key.substring(prefixLength), properties.get(key).toString());
      }
    }
    return filtered;
  }

  /**
   * Get an optional boolean from a dictionary.
   */
  public static Optional<Boolean> getOptCfgAsBoolean(Dictionary d, String key) {
    return getOptCfgAsBoolean(d::get, key);
  }

  /**
   * Get an optional boolean from a configuration map.
   */
  public static Optional<Boolean> getOptCfgAsBoolean(Map<String, ?> properties, String key) {
    return getOptCfgAsBoolean(properties::get, key);
  }

  private static Optional<Boolean> getOptCfgAsBoolean(Function<String, ?> getter, String key) {
    return Optional.ofNullable(getter.apply(key))
        .map(Object::toString)
        .flatMap(Strings::trimToNone)
        .map(Boolean::valueOf);
  }

  /**
   * Get a mandatory integer from a dictionary.
   *
   * @throws org.opencastproject.util.ConfigurationException
   *           key does not exist or is not an integer
   */
  public static int getCfgAsInt(Dictionary d, String key) throws ConfigurationException {
    try {
      return Integer.parseInt(getCfg(d, key));
    } catch (NumberFormatException e) {
      throw new ConfigurationException("Configuration property " + key + " not an integer");
    }
  }

  /**
   * Get a mandatory integer from a configuration map.
   *
   * @throws org.opencastproject.util.ConfigurationException
   *           key does not exist or is not an integer
   */
  public static int getCfgAsInt(Map<String, ?> properties, String key) throws ConfigurationException {
    try {
      return Integer.parseInt(getCfg(properties, key));
    } catch (NumberFormatException e) {
      throw new ConfigurationException("Configuration property " + key + " not an integer");
    }
  }

}
