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
package org.opencastproject.security.stub;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.opencastproject.security.api.AclScope;
import org.opencastproject.security.api.AuthorizationService;
import org.opencastproject.security.api.DefaultOrganization;
import org.opencastproject.security.api.JaxbOrganization;
import org.opencastproject.security.api.Organization;
import org.opencastproject.security.api.OrganizationDirectoryService;
import org.opencastproject.security.api.RoleDirectoryService;
import org.opencastproject.security.api.SecurityConstants;
import org.opencastproject.security.api.SecurityService;
import org.opencastproject.security.api.User;
import org.opencastproject.security.api.UserDirectoryService;
import org.opencastproject.security.util.SecurityUtil;
import org.opencastproject.util.NotFoundException;

import org.junit.Test;

import java.net.URL;
import java.util.concurrent.atomic.AtomicReference;


/** The stubs give and give every caller what the reference's default setup gives it. */
public class StubSecurityTest {

  // the beans are constructed by hand; their registration as default beans is the same as in common's CdiWiringTest
  private final StubSecurityService stub = new StubSecurityService("admin");
  private final SecurityService securityService = stub;
  private final OrganizationDirectoryService organizationDirectoryService = new StubOrganizationDirectoryService(
      stub.getDefaultOrganization());
  private final StubUserDirectoryService directory = new StubUserDirectoryService(stub);
  private final UserDirectoryService userDirectoryService = directory;
  private final RoleDirectoryService roleDirectoryService = directory;
  private final AuthorizationService authorizationService = new StubAuthorizationService();

  @Test
  public void defaultOrganizationAndUser() {
    Organization org = securityService.getOrganization();
    assertEquals(DefaultOrganization.DEFAULT_ORGANIZATION_ID, org.getId());
    assertEquals(DefaultOrganization.DEFAULT_ORGANIZATION_NAME, org.getName());

    User user = securityService.getUser();
    assertEquals("admin", user.getUsername());
    assertEquals(org.getId(), user.getOrganization().getId());
    assertTrue(user.hasRole(SecurityConstants.GLOBAL_ADMIN_ROLE));
    assertTrue(user.hasRole(org.getAdminRole()));
  }

  @Test
  public void runAsRestoresThePreviousValues() throws Exception {
    Organization org = organizationDirectoryService.getOrganization(DefaultOrganization.DEFAULT_ORGANIZATION_ID);
    User system = SecurityUtil.createSystemUser("system-user", org);
    User before = securityService.getUser();
    AtomicReference<String> inside = new AtomicReference<>();

    SecurityUtil.runAs(securityService, org, system, () -> inside.set(securityService.getUser().getUsername()));

    assertEquals("system-user", inside.get());
    assertSame(before, securityService.getUser());
  }

  @Test
  public void organizationDirectory() throws Exception {
    assertEquals(1, organizationDirectoryService.getOrganizations().size());
    assertSame(securityService.getOrganization(),
        organizationDirectoryService.getOrganization(DefaultOrganization.DEFAULT_ORGANIZATION_ID));
    assertSame(securityService.getOrganization(),
        organizationDirectoryService.getOrganization(new URL("http://anything.example.org:8080/x")));
    try {
      organizationDirectoryService.getOrganization("other");
      org.junit.Assert.fail("expected NotFoundException");
    } catch (NotFoundException expected) {
      // ok
    }
  }

  @Test
  public void userDirectory() {
    assertEquals(1, userDirectoryService.countUsers());
    assertEquals("admin", userDirectoryService.loadUser("admin").getUsername());
    assertNull(userDirectoryService.loadUser("nobody"));
    assertTrue(userDirectoryService.findUsers("adm*", 0, 10).hasNext());
    assertFalse(userDirectoryService.findUsers("nobody", 0, 10).hasNext());
    assertFalse(roleDirectoryService.findRoles("ROLE_ADMIN", null, 0, 0).isEmpty());
  }

  @Test
  public void authorizationPermitsEverything() {
    assertTrue(authorizationService.hasPermission(new org.opencastproject.security.api.AccessControlList(), "write"));
    assertEquals(AclScope.Global, authorizationService.getAcl(null, AclScope.Episode).getB());
  }

  @Test
  public void defaultOrganizationIsAJaxbOrganization() {
    assertTrue(securityService.getOrganization() instanceof JaxbOrganization);
  }
}
