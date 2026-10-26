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

package org.opencastproject.serviceregistry.impl;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.function.Executable;

/**
 * The assertions of JUnit 4 (message first) on top of JUnit 5, so that the ported tests of the old module, which are
 * full of {@code assertEquals("message", expected, actual)}, stay as they are.
 */
public final class JUnit4Asserts {

  private JUnit4Asserts() {
  }

  public static void assertEquals(Object expected, Object actual) {
    Assertions.assertEquals(expected, actual);
  }

  public static void assertEquals(long expected, long actual) {
    Assertions.assertEquals(expected, actual);
  }

  public static void assertEquals(double expected, double actual, double delta) {
    Assertions.assertEquals(expected, actual, delta);
  }

  public static void assertEquals(String message, Object expected, Object actual) {
    Assertions.assertEquals(expected, actual, message);
  }

  public static void assertEquals(String message, long expected, long actual) {
    Assertions.assertEquals(expected, actual, message);
  }

  public static void assertEquals(String message, double expected, double actual, double delta) {
    Assertions.assertEquals(expected, actual, delta, message);
  }

  public static void assertNotEquals(Object unexpected, Object actual) {
    Assertions.assertNotEquals(unexpected, actual);
  }

  public static void assertTrue(boolean condition) {
    Assertions.assertTrue(condition);
  }

  public static void assertTrue(String message, boolean condition) {
    Assertions.assertTrue(condition, message);
  }

  public static void assertFalse(boolean condition) {
    Assertions.assertFalse(condition);
  }

  public static void assertFalse(String message, boolean condition) {
    Assertions.assertFalse(condition, message);
  }

  public static void assertNull(Object actual) {
    Assertions.assertNull(actual);
  }

  public static void assertNull(String message, Object actual) {
    Assertions.assertNull(actual, message);
  }

  public static void assertNotNull(Object actual) {
    Assertions.assertNotNull(actual);
  }

  public static void assertNotNull(String message, Object actual) {
    Assertions.assertNotNull(actual, message);
  }

  public static <T extends Throwable> T assertThrows(Class<T> expectedType, Executable executable) {
    return Assertions.assertThrows(expectedType, executable);
  }

  public static void fail() {
    Assertions.fail();
  }

  public static void fail(String message) {
    Assertions.fail(message);
  }
}
