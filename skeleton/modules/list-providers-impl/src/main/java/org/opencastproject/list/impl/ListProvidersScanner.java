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

import static org.opencastproject.list.impl.ListProvidersServiceImpl.ALL_ORGANIZATIONS;
import static org.opencastproject.list.impl.ListProvidersServiceImpl.ResourceTuple;

import org.opencastproject.content.ContentChange;
import org.opencastproject.content.ContentEntry;
import org.opencastproject.content.ContentSources;
import org.opencastproject.list.api.ListProviderNotFoundException;
import org.opencastproject.list.api.ListProvidersService;
import org.opencastproject.list.api.ResourceListProvider;
import org.opencastproject.list.api.ResourceListQuery;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

/**
 * Turns the property files of the {@code listproviders} content type into list providers of the
 * {@link ListProvidersService} (ADR-0004; replaces the Felix FileInstall {@code ArtifactInstaller}).
 */
@ApplicationScoped
public class ListProvidersScanner {
  /** The content type of the property files defining the list providers **/
  public static final String CONTENT_TYPE = "listproviders";
  /** The key to look for in the properties file to name the list provider. **/
  public static final String LIST_NAME_KEY = "list.name";
  /** The key to look for in the properties file defining if the list's values should be translated */
  public static final String LIST_TRANSLATABLE_KEY = "list.translatable";
  /** The key to attach this list to a particular org, if not present then all orgs can get list **/
  public static final String LIST_ORG_KEY = "list.org";
  /** The key to define a default value **/
  public static final String LIST_DEFAULT_KEY = "list.default";

  private static final Logger logger = Logger.getLogger(ListProvidersScanner.class);

  /** The Map to go from content ids (file names) to list names. **/
  private final Map<String, ResourceTuple> fileToListNames = new HashMap<>();

  @Inject
  ListProvidersService listProvidersService;

  @Inject
  ContentSources contentSources;

  void onChange(@Observes ContentChange change) {
    if (!CONTENT_TYPE.equals(change.type())) {
      return;
    }
    synchronized (this) {
      switch (change.kind()) {
        case REMOVED -> uninstall(change.id());
        case ADDED -> install(change.id());
        case CHANGED -> update(change.id());
      }
    }
  }

  private Properties readEntry(String id) throws IOException {
    ContentEntry entry = contentSources.require(CONTENT_TYPE).get(id)
        .orElseThrow(() -> new IOException("entry vanished"));
    try (InputStream in = entry.open()) {
      return readProperties(in);
    }
  }

  static Properties readProperties(InputStream in) throws IOException {
    Properties properties = new Properties();
    properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
    return properties;
  }

  /**
   * Inner class used to represent a new list.
   */
  private static class SingleResourceListProviderImpl implements ResourceListProvider {
    private String listName;
    private String orgId;
    private Map<String, String> list;
    private boolean translatable;
    private String defaultKey;

    SingleResourceListProviderImpl(String listName, Map<String, String> list, String organizationId,
        boolean translatable) {
      this.listName = listName;
      this.list = list;
      this.orgId = organizationId;
      this.translatable = translatable;
    }

    public String getListName() {
      return listName;
    }

    @Override
    public String[] getListNames() {
      return new String[] { listName };
    }

    @Override
    public Map<String, String> getList(String listName, ResourceListQuery query)
            throws ListProviderNotFoundException {
      logger.debugf("Getting list %s with query %s for org %s", listName, query, orgId);
      if (this.listName.equals(listName)) {
        return Collections.unmodifiableMap(list);
      } else {
        throw new ListProviderNotFoundException("Unable to read list data from file");
      }
    }

    @Override
    public boolean isTranslatable(String listName) {
      return translatable;
    }

    public void setDefault(String defaultKey) {
      this.defaultKey = defaultKey;
    }

    @Override
    public String getDefault() {
      return defaultKey;
    }
  }

  /**
   * Adds a resource list provider to the provider service
   *
   * @param path the path to the property file
   * @param properties the properties from the property file
   */
  private void addResourceListProvider(String path, Properties properties) {
    String listName = properties.getProperty(LIST_NAME_KEY);
    if (StringUtils.isBlank(listName)) {
      logger.errorf("Unable to add %s as a list provider because the %s entry was empty. "
          + "Please add it to get this list provider to work.", path, LIST_NAME_KEY);
      return;
    }
    String defaultKey = properties.getProperty(LIST_DEFAULT_KEY);
    boolean translatable = BooleanUtils.toBoolean(properties.getProperty(LIST_TRANSLATABLE_KEY));
    String orgId = Objects.toString(properties.getProperty(LIST_ORG_KEY), ALL_ORGANIZATIONS);

    logger.infof("Adding %s for %s", listName, orgId);

    HashMap<String, String> list = new HashMap<>();
    for (Map.Entry<Object, Object> entry: properties.entrySet()) {
      switch (entry.getKey().toString().toLowerCase()) {
        case LIST_NAME_KEY:
        case LIST_TRANSLATABLE_KEY:
        case LIST_DEFAULT_KEY:
        case LIST_ORG_KEY:
          logger.debugf("Skipping key: %s", entry.getKey());
          break;
        default:
          list.put(entry.getKey().toString(), entry.getValue().toString());
          logger.debugf("Found entry: %s", entry);
      }
    }

    SingleResourceListProviderImpl listProvider = new SingleResourceListProviderImpl(
        listName,
        list,
        orgId,
        translatable);
    if (StringUtils.isNotBlank(defaultKey)) {
      listProvider.setDefault(defaultKey);
    }
    fileToListNames.put(path, new ResourceTuple(listName, orgId));
    listProvidersService.addProvider(listName, listProvider, orgId);
  }

  private void removeResourceListProvider(String id) {
    ResourceTuple resource = fileToListNames.remove(id);
    if (resource != null) {
      logger.infof("Removing %s for %s", resource.getResourceName(), resource.getOrganizationId());
      listProvidersService.removeProvider(resource.getResourceName(), resource.getOrganizationId());
    }
  }

  synchronized void install(String id) {
    logger.infof("Installing list provider %s", id);
    Properties properties;
    try {
      properties = readEntry(id);
    } catch (IOException e) {
      logger.errorf("Unable to read file %s", id);
      return;
    }
    addResourceListProvider(id, properties);
  }

  synchronized void update(String id) {
    logger.infof("Updating list provider %s", id);
    Properties properties;
    try {
      properties = readEntry(id);
    } catch (IOException e) {
      logger.errorf("Unable to read file %s", id);
      return;
    }
    // the list name or the org may have changed: drop what this file registered before
    ResourceTuple resource = fileToListNames.get(id);
    String listName = properties.getProperty(LIST_NAME_KEY);
    String orgId = Objects.toString(properties.getProperty(LIST_ORG_KEY), ALL_ORGANIZATIONS);
    if (resource != null && (!orgId.equals(resource.getOrganizationId())
        || !resource.getResourceName().equals(listName))) {
      removeResourceListProvider(id);
    }
    addResourceListProvider(id, properties);
  }

  synchronized void uninstall(String id) {
    logger.infof("Removing list provider %s", id);
    removeResourceListProvider(id);
  }
}
