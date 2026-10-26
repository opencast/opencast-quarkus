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

import static org.opencastproject.util.data.functions.Misc.chuck;

import org.opencastproject.job.api.AbstractJobProducer;
import org.opencastproject.job.api.Job;
import org.opencastproject.security.api.OrganizationDirectoryService;
import org.opencastproject.security.api.SecurityService;
import org.opencastproject.security.api.UserDirectoryService;
import org.opencastproject.serviceregistry.api.NopService;
import org.opencastproject.serviceregistry.api.ServiceRegistry;
import org.opencastproject.serviceregistry.api.ServiceRegistryException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.Optional;

/**
 * No operation service.
 * <p>
 * This dummy service just exists for creating jobs for testing purposes.
 */
@ApplicationScoped
public class NopServiceImpl extends AbstractJobProducer implements NopService {
  private static final Logger log = LoggerFactory.getLogger(NopServiceImpl.class);

  public static final String JOB_TYPE = "org.opencastproject.nop";

  public static final String PAYLOAD = "NopServicePayload";

  @Inject
  ServiceRegistry serviceRegistry;

  @Inject
  SecurityService securityService;

  @Inject
  UserDirectoryService userDirectoryService;

  @Inject
  OrganizationDirectoryService organizationDirectoryService;

  @Inject
  ServiceRegistryConfig config;

  public NopServiceImpl() {
    super(JOB_TYPE);
  }

  @PostConstruct
  void init() {
    activate(Optional.of(config.acceptJobLoadsExceeding()));
  }

  @Override
  protected ServiceRegistry getServiceRegistry() {
    return serviceRegistry;
  }

  @Override
  protected SecurityService getSecurityService() {
    return securityService;
  }

  @Override
  protected UserDirectoryService getUserDirectoryService() {
    return userDirectoryService;
  }

  @Override
  protected OrganizationDirectoryService getOrganizationDirectoryService() {
    return organizationDirectoryService;
  }

  @Override
  protected String process(Job job) throws Exception {
    log.info("Processing job {}", job.getId());
    return PAYLOAD;
  }

  @Override
  public Job nop() {
    try {
      return getServiceRegistry().createJob(getJobType(), "nop");
    } catch (ServiceRegistryException e) {
      return chuck(e);
    }
  }
}
