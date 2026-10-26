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

import org.opencastproject.list.api.ListProviderException;
import org.opencastproject.list.api.ListProviderNotFoundException;
import org.opencastproject.list.api.ListProvidersService;
import org.opencastproject.list.api.ResourceListProvider;
import org.opencastproject.list.api.ResourceListQuery;
import org.opencastproject.list.util.ListProviderUtil;
import org.opencastproject.security.api.SecurityService;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registry of list providers. Providers are added programmatically (the {@link ListProvidersScanner} does this for the
 * property files of the {@code listproviders} content type) or are CDI beans implementing {@link ResourceListProvider};
 * the latter replace the OSGi whiteboard registration of the reference and are picked up when first needed.
 */
@ApplicationScoped
public class ListProvidersServiceImpl implements ListProvidersService {

  static final String ALL_ORGANIZATIONS = "*";

  @Inject
  SecurityService securityService;

  @Inject
  @Any
  Instance<ResourceListProvider> beanProviders;

  private final Map<ResourceTuple, ResourceListProvider> providers = new ConcurrentHashMap<>();
  private volatile boolean beansRegistered;

  /**
   * Instances of this class represent unique keys for the parent {@link ConcurrentHashMap},
   * made up of both a provider ID and its associated organisation ID.
   */
  static class ResourceTuple {
    private final String resourceName;
    private final String organizationId;

    ResourceTuple(String resourceName, String organizationId) {
      this.resourceName = resourceName;
      this.organizationId = organizationId;
    }

    String getResourceName() {
      return resourceName;
    }

    String getOrganizationId() {
      return organizationId;
    }

    @Override
    public boolean equals(Object o) {
      if (this == o) {
        return true;
      }

      return o instanceof ResourceTuple
          && Objects.equals(resourceName, ((ResourceTuple) o).resourceName)
          && Objects.equals(organizationId, ((ResourceTuple) o).organizationId);
    }

    @Override
    public int hashCode() {
      return Objects.hash(resourceName, organizationId);
    }
  }

  /** For tests outside of a CDI container. */
  void setSecurityService(SecurityService securityService) {
    this.securityService = securityService;
    this.beansRegistered = true;
  }

  /** Registers the provider beans once; explicitly added providers of the same name win. */
  private void registerBeans() {
    if (beansRegistered) {
      return;
    }
    synchronized (this) {
      if (beansRegistered) {
        return;
      }
      if (beanProviders != null) {
        for (ResourceListProvider provider : beanProviders) {
          for (String listName : provider.getListNames()) {
            providers.putIfAbsent(new ResourceTuple(listName, ALL_ORGANIZATIONS), provider);
          }
        }
      }
      beansRegistered = true;
    }
  }

  public void addProvider(ResourceListProvider provider) {
    for (String listName : provider.getListNames()) {
      addProvider(listName, provider);
    }
  }

  public void removeProvider(ResourceListProvider provider) {
    for (String listName : provider.getListNames()) {
      removeProvider(listName);
    }
  }

  /**
   * @param resourceName the name of the provider
   * @return the queried list provider
   * @throws ListProviderNotFoundException if no list provider matches query
   */
  private ResourceListProvider getProvider(String resourceName)
          throws ListProviderNotFoundException {
    registerBeans();
    ResourceListProvider provider;
    String organizationId;

    if (securityService.getOrganization() != null) {
      organizationId = securityService.getOrganization().getId();
      provider = providers.get(new ResourceTuple(resourceName, organizationId));
      if (provider != null) {
        return provider;
      }
      // use default if no specific provider is set
      provider = providers.get(new ResourceTuple(resourceName, ALL_ORGANIZATIONS));
    } else {
      organizationId = ALL_ORGANIZATIONS;
      provider = providers.get(new ResourceTuple(resourceName, ALL_ORGANIZATIONS));
    }
    if (provider != null) {
      return provider;
    } else {
      throw new ListProviderNotFoundException("No provider found for organisation <"
          + organizationId + "> with the name " + resourceName);
    }
  }

  @Override
  public Map<String, String> getList(String listName, ResourceListQuery query, boolean inverseValueKey)
          throws ListProviderException {
    ResourceListProvider provider = getProvider(listName);
    Map<String, String> list = provider.getList(listName, query);
    return inverseValueKey ? ListProviderUtil.invertMap(list) : list;
  }

  @Override
  public boolean isTranslatable(String listName) throws ListProviderNotFoundException {
    ResourceListProvider provider = getProvider(listName);
    return provider.isTranslatable(listName);
  }

  @Override
  public String getDefault(String listName) throws ListProviderNotFoundException {
    ResourceListProvider provider = getProvider(listName);
    return provider.getDefault();
  }

  @Override
  public void addProvider(String listName, ResourceListProvider provider) {
    addProvider(listName, provider, ALL_ORGANIZATIONS);
  }

  @Override
  public void addProvider(String listName, ResourceListProvider provider, String organizationId) {
    providers.put(new ResourceTuple(listName, organizationId), provider);
  }

  @Override
  public void removeProvider(String name) {
    removeProvider(name, ALL_ORGANIZATIONS);
  }

  @Override
  public void removeProvider(String name, String organizationId) {
    providers.remove(new ResourceTuple(name, organizationId));
  }

  @Override
  public boolean hasProvider(String name) {
    return hasProvider(name, ALL_ORGANIZATIONS);
  }

  @Override
  public boolean hasProvider(String name, String organizationId) {
    registerBeans();
    return providers.containsKey(new ResourceTuple(name, organizationId));
  }

  @Override
  public List<String> getAvailableProviders() {
    registerBeans();
    List<String> sources = new ArrayList<>();
    for (ResourceTuple key : providers.keySet()) {
      sources.add(key.getResourceName());
    }
    return sources;
  }
}
