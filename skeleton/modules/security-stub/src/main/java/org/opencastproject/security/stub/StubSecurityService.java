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

import org.opencastproject.security.api.DefaultOrganization;
import org.opencastproject.security.api.JaxbOrganization;
import org.opencastproject.security.api.JaxbRole;
import org.opencastproject.security.api.JaxbUser;
import org.opencastproject.security.api.Organization;
import org.opencastproject.security.api.SecurityConstants;
import org.opencastproject.security.api.SecurityService;
import org.opencastproject.security.api.User;

import java.util.HashSet;
import java.util.Set;

import io.quarkus.arc.DefaultBean;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * The stub {@link SecurityService}: the current organization is always the {@link DefaultOrganization} and the current
 * user is the one fixed administrative user, unless the calling thread sets something else (the code base does that
 * for "run as" blocks and always restores the previous value afterwards, so the override is kept per thread).
 */
@ApplicationScoped
@DefaultBean
public class StubSecurityService implements SecurityService {

  /** The provider name the reference gives to the administrator it creates. */
  public static final String PROVIDER_NAME = "opencast";

  /** The roles of the fixed administrative user. */
  public static final String[] ADMIN_ROLES = { SecurityConstants.GLOBAL_ADMIN_ROLE,
      SecurityConstants.GLOBAL_SUDO_ROLE, "ROLE_USER", "ROLE_ADMIN_UI" };

  private final DefaultOrganization organization = new DefaultOrganization();

  private final ThreadLocal<Organization> organizationOverride = new ThreadLocal<>();
  private final ThreadLocal<User> userOverride = new ThreadLocal<>();
  private final ThreadLocal<String> userIp = new ThreadLocal<>();

  @Inject
  StubSecurityConfig config;

  private User adminUser;

  public StubSecurityService() {
  }

  /** For tests outside of a CDI container. */
  public StubSecurityService(String adminUserName) {
    adminUser = createAdminUser(organization, adminUserName);
  }

  @PostConstruct
  void init() {
    adminUser = createAdminUser(organization, config.adminUser());
  }

  /** Create the fixed administrative user of the given organization. */
  public static User createAdminUser(JaxbOrganization organization, String userName) {
    Set<JaxbRole> roles = new HashSet<>();
    for (String role : ADMIN_ROLES) {
      roles.add(new JaxbRole(role, organization));
    }
    roles.add(new JaxbRole(organization.getAdminRole(), organization));
    return new JaxbUser(userName, null, "Administrator", "admin@localhost", PROVIDER_NAME, organization, roles);
  }

  /** @return the one organization of this installation */
  public Organization getDefaultOrganization() {
    return organization;
  }

  /** @return the fixed administrative user */
  public User getDefaultUser() {
    return adminUser;
  }

  @Override
  public User getUser() throws IllegalStateException {
    User user = userOverride.get();
    return user != null ? user : adminUser;
  }

  @Override
  public Organization getOrganization() {
    Organization org = organizationOverride.get();
    return org != null ? org : organization;
  }

  @Override
  public String getUserIP() {
    return userIp.get();
  }

  /** Sets the organization of the calling thread, {@code null} restores the default organization. */
  @Override
  public void setOrganization(Organization organization) {
    set(organizationOverride, organization);
  }

  /** Sets the user of the calling thread, {@code null} restores the fixed administrative user. */
  @Override
  public void setUser(User user) {
    set(userOverride, user);
  }

  @Override
  public void setUserIP(String userIP) {
    set(userIp, userIP);
  }

  private static <T> void set(ThreadLocal<T> holder, T value) {
    if (value == null) {
      holder.remove();
    } else {
      holder.set(value);
    }
  }
}
