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

import org.opencastproject.persistence.DBSessionFactory;
import org.opencastproject.security.api.DefaultOrganization;
import org.opencastproject.security.api.JaxbOrganization;
import org.opencastproject.security.api.JaxbRole;
import org.opencastproject.security.api.JaxbUser;
import org.opencastproject.security.api.Organization;
import org.opencastproject.security.api.OrganizationDirectoryService;
import org.opencastproject.security.api.SecurityService;
import org.opencastproject.security.api.User;
import org.opencastproject.security.api.UserDirectoryService;

import org.easymock.EasyMock;

/**
 * Builds registries and dispatchers by hand on the database of the running test application, the way the old tests
 * wired the OSGi components with setters. Several registries on one database act as several nodes.
 */
public final class RegistryFixture {

  public static final Organization ORGANIZATION = new DefaultOrganization();

  private RegistryFixture() {
  }

  public static User anonymous() {
    JaxbOrganization jaxbOrganization = JaxbOrganization.fromOrganization(ORGANIZATION);
    return new JaxbUser("anonymous", "test", jaxbOrganization,
        new JaxbRole(jaxbOrganization.getAnonymousRole(), jaxbOrganization));
  }

  public static SecurityService securityService() {
    SecurityService securityService = EasyMock.createNiceMock(SecurityService.class);
    EasyMock.expect(securityService.getUser()).andReturn(anonymous()).anyTimes();
    EasyMock.expect(securityService.getOrganization()).andReturn(ORGANIZATION).anyTimes();
    EasyMock.replay(securityService);
    return securityService;
  }

  public static OrganizationDirectoryService organizationDirectoryService() throws Exception {
    OrganizationDirectoryService service = EasyMock.createMock(OrganizationDirectoryService.class);
    EasyMock.expect(service.getOrganization((String) EasyMock.anyObject())).andReturn(ORGANIZATION).anyTimes();
    EasyMock.replay(service);
    return service;
  }

  public static UserDirectoryService userDirectoryService() {
    UserDirectoryService service = EasyMock.createNiceMock(UserDirectoryService.class);
    EasyMock.expect(service.loadUser(EasyMock.anyString())).andReturn(anonymous()).anyTimes();
    EasyMock.replay(service);
    return service;
  }

  /**
   * Empties the registry tables. The old tests got a fresh in-memory database for every test; the tests of the new
   * module share the database of the running application.
   */
  public static void clean(DBSessionFactory sessions) {
    sessions.createSession().execTx(em -> {
      em.createNativeQuery("DELETE FROM oc_job_argument").executeUpdate();
      em.createNativeQuery("UPDATE oc_job SET parent = NULL, root = NULL").executeUpdate();
      em.createNativeQuery("DELETE FROM oc_job").executeUpdate();
      em.createNativeQuery("DELETE FROM oc_incident").executeUpdate();
      em.createNativeQuery("DELETE FROM oc_service_registration").executeUpdate();
      em.createNativeQuery("DELETE FROM oc_host_registration").executeUpdate();
      return null;
    });
    releaseDispatchLease(sessions);
  }

  /** Frees the dispatcher lease that an earlier test may still hold (a lease is valid for minutes). */
  public static void releaseDispatchLease(DBSessionFactory sessions) {
    sessions.createSession().execTx(em -> em.createNativeQuery(
        "UPDATE oc_dispatch_lock SET owner = NULL, lease_expires = ?1")
        .setParameter(1, java.sql.Timestamp.from(java.time.Instant.parse("2000-01-01T00:00:00Z"))).executeUpdate());
  }

  /** A registry for the node with the given URL (not started by CDI, activated by this call). */
  public static ServiceRegistryJpaImpl registry(DBSessionFactory sessions, TestConfig config,
      DispatchHttpClient client) {
    var registry = new ServiceRegistryJpaImpl();
    registry.dbSessionFactory = sessions;
    registry.config = config;
    registry.securityService = securityService();
    registry.client = client;
    registry.activate();
    return registry;
  }

  public static ServiceRegistryJpaImpl registry(DBSessionFactory sessions) {
    return registry(sessions, new TestConfig(), new TestDispatchHttpClient());
  }

  /** A dispatcher for the registry; periodic dispatching is not started, tests call the runner by hand. */
  public static JobDispatcher dispatcher(DBSessionFactory sessions, ServiceRegistryJpaImpl registry)
      throws Exception {
    var dispatcher = new JobDispatcher();
    dispatcher.serviceRegistry = registry;
    dispatcher.securityService = registry.securityService;
    dispatcher.organizationDirectoryService = organizationDirectoryService();
    dispatcher.userDirectoryService = userDirectoryService();
    dispatcher.client = registry.client;
    dispatcher.dbSessionFactory = sessions;
    dispatcher.config = registry.config;
    dispatcher.db = sessions.createSession();
    dispatcher.scheduledExecutor = new java.util.concurrent.ScheduledThreadPoolExecutor(1);
    return dispatcher;
  }
}
