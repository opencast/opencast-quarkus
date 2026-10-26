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

import static org.opencastproject.db.Queries.namedQuery;

import org.opencastproject.persistence.DBSession;
import org.opencastproject.persistence.DBSessionFactory;
import org.opencastproject.serviceregistry.api.IncidentService;
import org.opencastproject.serviceregistry.api.ServiceRegistry;
import org.opencastproject.serviceregistry.impl.jpa.IncidentTextDto;
import org.opencastproject.workflow.api.WorkflowService;

import org.apache.commons.io.FilenameUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.quarkus.runtime.StartupEvent;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.io.IOException;
import java.io.InputStream;
import java.net.JarURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The incident service. Replaces {@code OsgiIncidentService}: instead of scanning the bundles for
 * {@code incident-l10n/*.properties} when they are installed, the class path is scanned once at startup.
 * The workflow service is a lazy reference because the workflow service itself uses the registry and, through it, this
 * service (a dependency cycle).
 */
@ApplicationScoped
public class IncidentServiceImpl extends AbstractIncidentService implements IncidentService {

  private static final Logger logger = LoggerFactory.getLogger(IncidentServiceImpl.class);

  /** Class path directory with the incident texts of a module, one properties file per language. */
  public static final String INCIDENT_L10N_DIR = "incident-l10n";

  private static final String PROPERTIES_EXTENSION = ".properties";

  @Inject
  ServiceRegistry serviceRegistry;

  @Inject
  Instance<WorkflowService> workflowService;

  @Inject
  DBSessionFactory dbSessionFactory;

  private DBSession db;

  @Override
  protected ServiceRegistry getServiceRegistry() {
    return serviceRegistry;
  }

  @Override
  protected WorkflowService getWorkflowService() {
    return workflowService.isResolvable() ? workflowService.get() : null;
  }

  @Override
  protected DBSession getDBSession() {
    return db;
  }

  @PostConstruct
  void init() {
    db = dbSessionFactory.createSession();
  }

  /** Scans the class path for incident localizations at startup. */
  void onStart(@Observes StartupEvent event) {
    logger.info("Scanning the class path for incident localizations");
    try {
      storeIncidentTexts(Thread.currentThread().getContextClassLoader());
    } catch (IOException e) {
      logger.warn("Unable to scan the class path for incident localizations", e);
    }
  }

  void storeIncidentTexts(ClassLoader loader) throws IOException {
    for (var url : findPropertiesFiles(loader)) {
      // e.g. org.opencastproject.composer.properties or org.opencastproject.composer_de.properties
      final String fullResourceName = FilenameUtils.getBaseName(url.getPath());
      final String[] fullResourceNameParts = fullResourceName.split("_");
      // part 0 contains the key base, e.g. org.opencastproject.composer
      final String keyBase = fullResourceNameParts[0];
      final List<String> locale = Arrays.stream(fullResourceNameParts).skip(1).collect(Collectors.toList());
      final Properties texts = new Properties();
      try (InputStream in = url.openStream()) {
        texts.load(in);
      }
      for (String key : texts.stringPropertyNames()) {
        final String text = texts.getProperty(key);
        final String dbKey = Stream.concat(Stream.of(keyBase, key), locale.stream())
            .collect(Collectors.joining("."));
        logger.debug("Storing text {}={}", dbKey, text);
        db.execTx(namedQuery.persistOrUpdate(IncidentTextDto.mk(dbKey, text)));
      }
    }
  }

  /** All {@code incident-l10n/*.properties} resources of the class path, in directories and in jars. */
  static List<URL> findPropertiesFiles(ClassLoader loader) throws IOException {
    List<URL> found = new ArrayList<>();
    Enumeration<URL> dirs = loader.getResources(INCIDENT_L10N_DIR);
    for (URL dir : Collections.list(dirs)) {
      try {
        if ("file".equals(dir.getProtocol())) {
          try (Stream<Path> files = Files.list(Path.of(dir.toURI()))) {
            for (Path file : files.filter(f -> f.toString().endsWith(PROPERTIES_EXTENSION)).toList()) {
              found.add(file.toUri().toURL());
            }
          }
        } else if ("jar".equals(dir.getProtocol())) {
          var connection = (JarURLConnection) dir.openConnection();
          connection.setUseCaches(false);
          try (var jar = connection.getJarFile()) {
            String prefix = INCIDENT_L10N_DIR + "/";
            for (var entry : Collections.list(jar.entries())) {
              String name = entry.getName();
              if (name.startsWith(prefix) && name.endsWith(PROPERTIES_EXTENSION)
                  && name.indexOf('/', prefix.length()) < 0) {
                found.add(URI.create("jar:" + connection.getJarFileURL() + "!/" + name).toURL());
              }
            }
          }
        }
      } catch (URISyntaxException e) {
        logger.warn("Skipping {}", dir, e);
      }
    }
    return found;
  }
}
