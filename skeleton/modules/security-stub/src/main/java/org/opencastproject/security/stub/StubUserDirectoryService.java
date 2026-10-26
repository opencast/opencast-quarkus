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

import org.opencastproject.security.api.Role;
import org.opencastproject.security.api.RoleDirectoryService;
import org.opencastproject.security.api.User;
import org.opencastproject.security.api.UserDirectoryService;

import org.apache.commons.lang3.StringUtils;

import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * The stub {@link UserDirectoryService} and {@link RoleDirectoryService}: the only user is the fixed administrative
 * user, the only roles are its roles. Unknown users are not found ({@code null}), as with the real directory.
 */
@ApplicationScoped
@DefaultBean
public class StubUserDirectoryService implements UserDirectoryService, RoleDirectoryService {

  private final StubSecurityService securityService;

  @Inject
  public StubUserDirectoryService(StubSecurityService securityService) {
    this.securityService = securityService;
  }

  @Override
  public List<User> getUsers() {
    return List.of(securityService.getDefaultUser());
  }

  @Override
  public User loadUser(String userName) {
    User user = securityService.getDefaultUser();
    return user.getUsername().equals(userName) ? user : null;
  }

  @Override
  public Iterator<User> findUsers(String query, int offset, int limit) {
    final String q = StringUtils.trimToEmpty(query).replace("*", "").toLowerCase(Locale.ROOT);
    User user = securityService.getDefaultUser();
    boolean matches = user.getUsername().toLowerCase(Locale.ROOT).contains(q)
        || StringUtils.defaultString(user.getName()).toLowerCase(Locale.ROOT).contains(q);
    if (!matches || offset > 0 || limit < 0) {
      return List.<User>of().iterator();
    }
    return List.of(user).iterator();
  }

  @Override
  public long countUsers() {
    return 1;
  }

  @Override
  public void invalidate(String userName) {
    // nothing is cached
  }

  @Override
  public List<Role> findRoles(String query, Role.Target target, int offset, int limit, Boolean hasUser) {
    final String q = StringUtils.trimToEmpty(query).replace("*", "").toLowerCase(Locale.ROOT);
    List<Role> roles = securityService.getDefaultUser().getRoles().stream()
        .filter(r -> r.getName().toLowerCase(Locale.ROOT).contains(q))
        .sorted((a, b) -> a.getName().compareTo(b.getName()))
        .skip(Math.max(offset, 0))
        .collect(Collectors.toList());
    return limit > 0 && roles.size() > limit ? roles.subList(0, limit) : roles;
  }
}
