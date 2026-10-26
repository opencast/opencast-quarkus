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

package org.opencastproject.composer.impl.endpoint;

import org.opencastproject.inspection.api.MediaInspectionService;
import org.opencastproject.security.api.OrganizationDirectoryService;
import org.opencastproject.security.api.SecurityService;
import org.opencastproject.security.api.UserDirectoryService;
import org.opencastproject.serviceregistry.api.IncidentService;
import org.opencastproject.serviceregistry.api.ServiceRegistry;
import org.opencastproject.serviceregistry.api.ServiceRegistryInMemoryImpl;
import org.opencastproject.util.NotFoundException;
import org.opencastproject.workspace.api.Workspace;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;

import org.easymock.EasyMock;

/**
 * The collaborators of the composer service that this module does not provide. The workspace never finds a file, so a
 * dispatched job fails in a defined way without running ffmpeg.
 */
public class ComposerTestBeans {

  @Produces
  @ApplicationScoped
  ServiceRegistry serviceRegistry(SecurityService security, UserDirectoryService users,
      OrganizationDirectoryService organizations) throws Exception {
    IncidentService incidents = EasyMock.createNiceMock(IncidentService.class);
    EasyMock.replay(incidents);
    return new ServiceRegistryInMemoryImpl(null, 4.0f, security, users, organizations, incidents) {
      @Override
      public float getOwnLoad() {
        return 0f;
      }
    };
  }

  @Produces
  @ApplicationScoped
  Workspace workspace() throws Exception {
    Workspace workspace = EasyMock.createNiceMock(Workspace.class);
    EasyMock.expect(workspace.get(EasyMock.anyObject())).andThrow(new NotFoundException()).anyTimes();
    EasyMock.expect(workspace.get(EasyMock.anyObject(), EasyMock.anyBoolean())).andThrow(new NotFoundException())
        .anyTimes();
    EasyMock.replay(workspace);
    return workspace;
  }

  @Produces
  @ApplicationScoped
  MediaInspectionService inspection() {
    MediaInspectionService service = EasyMock.createNiceMock(MediaInspectionService.class);
    EasyMock.replay(service);
    return service;
  }
}
