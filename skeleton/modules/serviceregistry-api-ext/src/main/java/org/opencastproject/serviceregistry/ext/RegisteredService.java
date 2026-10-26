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

package org.opencastproject.serviceregistry.ext;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a JAX-RS resource class as a service that is registered in the service registry when the node starts
 * (ADR-0006, decision 2). It replaces the OSGi service properties {@code opencast.service.type},
 * {@code opencast.service.path}, {@code opencast.service.jobproducer} and {@code opencast.service.publish} that the
 * {@code RestServiceTracker} used to read.
 *
 * <p>A startup component of the registry implementation finds all annotated classes that are CDI beans of the running
 * application, registers them for this node and unregisters them on shutdown. Nothing is registered for a class that
 * is not part of the application (e.g. not in the distribution of this node role).
 *
 * <p>Job producers must serve {@code POST} and {@code HEAD} on {@code <internal path>/dispatch}, e.g. by extending
 * {@code AbstractJobProducerEndpoint}; the dispatcher and the heartbeat call it there, see {@link InternalPaths}.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface RegisteredService {

  /** The service type, an arbitrary id such as {@code org.opencastproject.composer}; the key of the registration. */
  String type();

  /**
   * The path of the service, without the {@code /internal} prefix (e.g. {@code /composer}); this is what the registry
   * stores and shows. Empty: the value of the class's {@code @Path} with a leading {@code /internal} removed.
   */
  String path() default "";

  /** Whether the service produces long-running jobs that are dispatched to it ({@code .../dispatch}). */
  boolean jobProducer() default false;

  /** Whether the service is registered at all; false keeps a resource out of the registry (old {@code publish}). */
  boolean publish() default true;
}
