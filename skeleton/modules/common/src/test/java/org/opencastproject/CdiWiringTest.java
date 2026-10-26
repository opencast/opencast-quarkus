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
package org.opencastproject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.db.DBSessionFactory;
import org.opencastproject.db.DBSessionFactoryImpl;
import org.opencastproject.mediapackage.ChainingMediaPackageSerializer;
import org.opencastproject.mediapackage.MediaPackageSerializer;

import org.junit.jupiter.api.Test;

import java.net.URI;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;

/** The CDI wiring that replaced the OSGi declarative services of {@code common} (ADR-0003). */
@QuarkusTest
public class CdiWiringTest {

  @Inject
  MediaPackageSerializer serializer;

  @Inject
  DBSessionFactory dbSessionFactory;



  @Test
  public void aSingleMediaPackageSerializerIsTheChain() throws Exception {
    // the chain has priority 1000 as the OSGi service ranking did, and finds the other serializer without
    // including itself
    assertInstanceOf(ChainingMediaPackageSerializer.class, serializer);
    assertEquals(new URI("file:///tmp/file/encoded"), serializer.encodeURI(new URI("file:///tmp/file")));
  }

  @Test
  public void dbSessionFactoryReadsItsConfiguration() {
    assertInstanceOf(DBSessionFactoryImpl.class, dbSessionFactory);
    assertEquals(DBSessionFactoryImpl.DEFAULT_MAX_TRANSACTION_RETRIES,
        ((DBSessionFactoryImpl) dbSessionFactory).getMaxTransactionRetries());
    assertTrue(((DBSessionFactoryImpl) dbSessionFactory).getMaxTransactionRetries() > 0);
  }
}
