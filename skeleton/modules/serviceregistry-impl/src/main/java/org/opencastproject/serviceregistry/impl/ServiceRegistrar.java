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

import org.opencastproject.serviceregistry.api.ServiceRegistry;
import org.opencastproject.serviceregistry.api.ServiceRegistryException;
import org.opencastproject.serviceregistry.ext.InternalPaths;
import org.opencastproject.serviceregistry.ext.RegisteredService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.quarkus.arc.Arc;
import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.inject.Inject;
import jakarta.ws.rs.Path;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registers the services of this node in the service registry (ADR-0006, decision 2). Replaces the OSGi
 * {@code RestServiceTracker}: at startup every CDI bean whose class carries {@link RegisteredService} is registered
 * under its type and path, with the job producer flag; at shutdown the services are unregistered again. A resource
 * class that is not in the application (not part of the distribution of this node role) is not registered.
 */
@ApplicationScoped
public class ServiceRegistrar {

  private static final Logger logger = LoggerFactory.getLogger(ServiceRegistrar.class);

  /** What the annotation of a class says: the registration of the service. */
  public record Registration(String type, String path, boolean jobProducer, Class<?> resource) {
  }

  @Inject
  ServiceRegistry serviceRegistry;

  private final List<Registration> registered = new ArrayList<>();

  void onStart(@Observes StartupEvent event) {
    registerAll(discover());
  }

  void onStop(@Observes @Priority(2000) ShutdownEvent event) {
    unregisterAll();
  }

  /** All annotated beans of the application. */
  public List<Registration> discover() {
    Map<String, Registration> byType = new LinkedHashMap<>();
    for (Bean<?> bean : Arc.container().beanManager().getBeans(Object.class, Any.Literal.INSTANCE)) {
      Class<?> clazz = bean.getBeanClass();
      var registration = describe(clazz);
      if (registration != null) {
        Registration previous = byType.put(registration.type(), registration);
        if (previous != null && !previous.equals(registration)) {
          logger.warn("Service type {} is declared by {} and {}: the latter wins", registration.type(),
              previous.resource().getName(), clazz.getName());
        }
      }
    }
    return new ArrayList<>(byType.values());
  }

  /** The registration declared on the class, or null if it is not annotated or not to be published. */
  static Registration describe(Class<?> clazz) {
    RegisteredService annotation = clazz.getAnnotation(RegisteredService.class);
    if (annotation == null) {
      return null;
    }
    if (!annotation.publish()) {
      logger.debug("Not registering service {} in the service registry by configuration", annotation.type());
      return null;
    }
    String path = annotation.path();
    if (path.isEmpty()) {
      Path jaxrsPath = clazz.getAnnotation(Path.class);
      if (jaxrsPath == null) {
        throw new IllegalStateException(clazz.getName() + " declares a service type but neither a path in "
            + "@RegisteredService nor a @Path");
      }
      path = InternalPaths.external(jaxrsPath.value().startsWith("/") ? jaxrsPath.value() : "/" + jaxrsPath.value());
    }
    return new Registration(annotation.type(), path, annotation.jobProducer(), clazz);
  }

  public synchronized void registerAll(List<Registration> registrations) {
    String host = serviceRegistry.getRegistryHostname();
    for (Registration r : registrations) {
      try {
        serviceRegistry.registerService(r.type(), host, r.path(), r.jobProducer());
        registered.add(r);
        logger.info("Registered service {} at {}{} (job producer: {})", r.type(), host, r.path(), r.jobProducer());
      } catch (ServiceRegistryException e) {
        logger.warn("Unable to register service {} on host {}", r.type(), host, e);
      }
    }
  }

  public synchronized void unregisterAll() {
    String host = serviceRegistry.getRegistryHostname();
    for (Registration r : registered) {
      try {
        serviceRegistry.unRegisterService(r.type(), host);
      } catch (ServiceRegistryException | RuntimeException e) {
        logger.warn("Unable to unregister service {} on host {}", r.type(), host, e);
      }
    }
    registered.clear();
  }

  /** The services registered by this component. */
  public synchronized List<Registration> registered() {
    return List.copyOf(registered);
  }
}
