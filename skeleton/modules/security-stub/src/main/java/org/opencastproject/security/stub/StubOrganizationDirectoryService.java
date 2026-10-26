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
import org.opencastproject.security.api.Organization;
import org.opencastproject.security.api.OrganizationDirectoryListener;
import org.opencastproject.security.api.OrganizationDirectoryService;
import org.opencastproject.util.NotFoundException;

import java.net.URL;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * The stub {@link OrganizationDirectoryService}: knows exactly one organization, the {@link DefaultOrganization}.
 * Every URL belongs to it. The organization never changes, so registered listeners are never called.
 */
@ApplicationScoped
@DefaultBean
public class StubOrganizationDirectoryService implements OrganizationDirectoryService {

  private final List<OrganizationDirectoryListener> listeners = new CopyOnWriteArrayList<>();

  private final Organization organization;

  @Inject
  public StubOrganizationDirectoryService(StubSecurityService securityService) {
    this.organization = securityService.getDefaultOrganization();
  }

  /** For tests outside of a CDI container. */
  public StubOrganizationDirectoryService(Organization organization) {
    this.organization = organization;
  }

  @Override
  public Organization getOrganization(String id) throws NotFoundException {
    if (organization.getId().equals(id)) {
      return organization;
    }
    throw new NotFoundException("Organization " + id + " not found");
  }

  @Override
  public Organization getOrganization(URL url) throws NotFoundException {
    return organization;
  }

  @Override
  public List<Organization> getOrganizations() {
    return List.of(organization);
  }

  @Override
  public void addOrganizationDirectoryListener(OrganizationDirectoryListener listener) {
    listeners.add(listener);
  }

  @Override
  public void removeOrganizationDirectoryListener(OrganizationDirectoryListener listener) {
    listeners.remove(listener);
  }
}
