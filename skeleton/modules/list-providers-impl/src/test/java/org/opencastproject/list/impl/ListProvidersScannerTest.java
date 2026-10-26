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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.opencastproject.content.ContentEntry;
import org.opencastproject.content.ContentSource;
import org.opencastproject.content.ContentSources;
import org.opencastproject.list.api.DefaultResourceListQuery;
import org.opencastproject.list.api.ListProviderException;
import org.opencastproject.list.api.ResourceListQuery;
import org.opencastproject.security.api.Organization;
import org.opencastproject.security.api.SecurityService;

import org.easymock.EasyMock;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Map;

public class ListProvidersScannerTest {
  private String listName;
  private Organization defaultOrg;
  private Organization specificOrg;
  private ListProvidersScanner listProvidersScanner;
  private ListProvidersServiceImpl listProvidersService;
  private SecurityService securityService;

  /** Serves the test resources as the entries of the list provider content type. */
  private static class ResourceSources implements ContentSources {
    @Override
    public Optional<ContentSource> source(String type) {
      return Optional.of(new ContentSource() {
        @Override
        public String type() {
          return type;
        }

        @Override
        public List<ContentEntry> list() {
          return List.of();
        }

        @Override
        public Optional<ContentEntry> get(String id) {
          return Optional.of(new ContentEntry() {
            @Override
            public String id() {
              return id;
            }

            @Override
            public Instant lastModified() {
              return Instant.EPOCH;
            }

            @Override
            public InputStream open() throws IOException {
              InputStream in = ListProvidersScannerTest.class.getResourceAsStream("/" + id);
              if (in == null) {
                throw new IOException("no such resource " + id);
              }
              return in;
            }
          });
        }
      });
    }

    @Override
    public int refresh(String type) {
      return 0;
    }
  }

  @Before
  public void setUp() {
    listName = "TEST.LIST.NAME";
    defaultOrg = EasyMock.createNiceMock(Organization.class);
    specificOrg = EasyMock.createNiceMock(Organization.class);
    listProvidersService = new ListProvidersServiceImpl();
    listProvidersScanner = new ListProvidersScanner();
    securityService = EasyMock.createNiceMock(SecurityService.class);
    listProvidersService.setSecurityService(securityService);
    listProvidersScanner.listProvidersService = listProvidersService;
    listProvidersScanner.contentSources = new ResourceSources();
  }

  @Test
  public void testDefaultInstall() throws Exception {
    EasyMock.expect(securityService.getOrganization()).andReturn(defaultOrg).anyTimes();
    EasyMock.expect(defaultOrg.getId()).andReturn("mh_default_org").anyTimes();

    String file = "ListProvidersScannerTest-GoodProperties.properties";
    listProvidersScanner.install(file);

    EasyMock.replay(securityService, defaultOrg);

    assertTrue("Provider has not been registered", listProvidersService.hasProvider(listName));
    assertEquals(1, listProvidersService.getAvailableProviders().size());
    assertEquals(3, listProvidersService
            .getList(listName, null, false).size()
    );
    assertEquals(listName, listProvidersService.getAvailableProviders().get(0));
    assertEquals("TEST.VALUE.1", listProvidersService
            .getList(listName, null, false)
            .get("TEST.KEY.1")
    );
  }

  @Test
  public void testDefaultUpdate() throws Exception {
    String file = "ListProvidersScannerTest-GoodProperties.properties";
    listProvidersScanner.update(file);
    Map<String, String> dictionary = listProvidersService.getList(listName, null, false);

    assertEquals("TEST.VALUE.1", dictionary.get("TEST.KEY.1"));
    assertEquals("TEST.VALUE.2", dictionary.get("TEST.KEY.2"));
    assertEquals("TEST.VALUE.3", dictionary.get("TEST.KEY.3"));
  }

  @Test
  public void testDefaultUninstall() throws Exception {
    String file = "ListProvidersScannerTest-GoodProperties.properties";
    listProvidersScanner.uninstall(file);
    assertFalse("Provider was not removed", listProvidersService.hasProvider(listName));
  }

  @Test
  public void testSpecificOrgInstall() throws Exception {
    EasyMock.expect(securityService.getOrganization()).andReturn(specificOrg).anyTimes();
    EasyMock.expect(specificOrg.getId()).andReturn("org1").anyTimes();

    listName = "TEST.LIST.NAME";
    String file = "ListProvidersScannerTest-AllProperties.properties";
    listProvidersScanner.install(file);

    EasyMock.replay();

    assertTrue("Provider has not been registered", listProvidersService.hasProvider(listName, "org1"));
  }

  @Test
  public void testSpecificOrgUninstall() throws Exception {
    EasyMock.expect(securityService.getOrganization()).andReturn(specificOrg).anyTimes();
    EasyMock.expect(specificOrg.getId()).andReturn("org1").anyTimes();
    listName = "TEST.LIST.NAME";
    String file = "ListProvidersScannerTest-AllProperties.properties";
    listProvidersScanner.uninstall(file);

    EasyMock.replay();

    assertFalse("Provider was not removed", listProvidersService.hasProvider(listName, "org1"));
  }

  @Test
  public void testIsTranslatable() throws Exception {
    EasyMock.expect(securityService.getOrganization()).andReturn(specificOrg).anyTimes();
    EasyMock.expect(specificOrg.getId()).andReturn("org1").anyTimes();
    listName = "TEST.LIST.NAME";
    String file = "ListProvidersScannerTest-AllProperties.properties";
    listProvidersScanner.install(file);

    EasyMock.replay(securityService, specificOrg);

    assertTrue("Translatable property not read correctly", listProvidersService.isTranslatable(listName));
  }

  @Test
  public void testGetDefault() throws Exception {
    EasyMock.expect(securityService.getOrganization()).andReturn(specificOrg).anyTimes();
    EasyMock.expect(specificOrg.getId()).andReturn("org1").anyTimes();
    listName = "TEST.LIST.NAME";
    String fileWithDefault = "ListProvidersScannerTest-AllProperties.properties";
    listProvidersScanner.install(fileWithDefault);

    EasyMock.replay(securityService, specificOrg);

    assertEquals("TEST.VALUE.1", listProvidersService.getDefault(listName));
  }

  @Test
  public void testThrowsExceptions() throws Exception {
    String file = "ListProvidersScannerTest-WithOrg.properties";
    listProvidersScanner.install(file);
    try {
      listProvidersService.getDefault(listName);
    } catch (ListProviderException e) {
      assertEquals("No provider found for organisation <*> with the name " + listName, e.getMessage());
    }
  }

  @Test
  public void testInstallInputMissingListNameInPropertiesFileExpectsNotAddedToService() throws Exception {
    String file = "ListProvidersScannerTest-MissingListName.properties";
    listProvidersScanner.install(file);

    assertFalse("Provider should not be added without a name", listProvidersService.hasProvider(listName));
  }

  @Test
  public void testInstallInputEmptyListNameInPropertiesFileExpectsNotAddedToService() throws Exception {
    String file = "ListProvidersScannerTest-EmptyListName.properties";
    listProvidersScanner.install(file);

    assertFalse("Provider should not be added without a name", listProvidersService.hasProvider(listName));
  }

  @Test
  public void testInstallInputOrgInPropertiesFileExpectsAddedToService() throws Exception {
    Organization org1 = EasyMock.createMock(Organization.class);
    EasyMock.expect(org1.getId()).andReturn("org1").anyTimes();
    EasyMock.replay(org1);

    Organization org2 = EasyMock.createMock(Organization.class);
    EasyMock.expect(org2.getId()).andReturn("org2").anyTimes();
    EasyMock.replay(org2);

    EasyMock.expect(securityService.getOrganization()).andReturn(org1).anyTimes();
    EasyMock.replay(securityService);

    String file = "ListProvidersScannerTest-WithOrg.properties";
    listProvidersScanner.install(file);

    ResourceListQuery query = new DefaultResourceListQuery();

    assertEquals(1, listProvidersService.getAvailableProviders().size());
    assertEquals(listName, listProvidersService.getAvailableProviders().get(0));
    assertEquals("org1", org1.getId());
    assertTrue("Provider is not registered", listProvidersService.hasProvider(listName, org1.getId()));
    Map<String, String> dictionary = listProvidersService.getList(listName, query, false);

    assertEquals(3, dictionary.size());

    assertEquals("TEST.VALUE.1", dictionary.get("TEST.KEY.1"));
    assertEquals("TEST.VALUE.2", dictionary.get("TEST.KEY.2"));
    assertEquals("TEST.VALUE.3", dictionary.get("TEST.KEY.3"));
  }
}
