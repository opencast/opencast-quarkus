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

package org.opencastproject.devtools;

import org.opencastproject.inspection.api.MediaInspectionService;
import org.opencastproject.inspection.api.util.Options;
import org.opencastproject.job.api.JaxbJob;
import org.opencastproject.job.api.Job;
import org.opencastproject.mediapackage.MediaPackageElement;
import org.opencastproject.mediapackage.MediaPackageElementBuilderFactory;
import org.opencastproject.mediapackage.MediaPackageElements;
import org.opencastproject.serviceregistry.api.ServiceRegistry;

import java.net.URI;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * Development resource: submit an inspection job and look at jobs. On an admin node the {@link MediaInspectionService}
 * is the remote proxy, so {@code /dev/inspect} sends the request to a worker over mTLS exactly as a workflow operation
 * will; the job is then dispatched to a worker by the dispatcher. On a worker the call stays local.
 */
@Path("/dev")
@ApplicationScoped
public class DevResource {

  @Inject
  MediaInspectionService inspectionService;

  @Inject
  ServiceRegistry serviceRegistry;

  /** Submit an inspection job for a media file that the workspace can read (a working file repository URL). */
  @GET
  @Path("inspect")
  @Produces(MediaType.TEXT_XML)
  public Response inspect(@QueryParam("uri") URI uri) throws Exception {
    if (uri == null) {
      throw new WebApplicationException("parameter uri is required", Response.Status.BAD_REQUEST);
    }
    Job job = inspectionService.inspect(uri, Options.NO_OPTION);
    return Response.ok(new JaxbJob(job)).build();
  }

  /** Submit an enrich job for a track at the given URI: the remote proxy posts the element to a worker. */
  @GET
  @Path("enrich")
  @Produces(MediaType.TEXT_XML)
  public Response enrich(@QueryParam("uri") URI uri, @QueryParam("override") boolean override) throws Exception {
    if (uri == null) {
      throw new WebApplicationException("parameter uri is required", Response.Status.BAD_REQUEST);
    }
    MediaPackageElement element = MediaPackageElementBuilderFactory.newInstance().newElementBuilder()
        .elementFromURI(uri, MediaPackageElement.Type.Track, MediaPackageElements.PRESENTER_SOURCE);
    Job job = inspectionService.enrich(element, override);
    return Response.ok(new JaxbJob(job)).build();
  }

  /** A job from the registry: state, host that ran it, payload (the inspected track). */
  @GET
  @Path("job/{id}")
  @Produces(MediaType.TEXT_XML)
  public Response job(@PathParam("id") long id) throws Exception {
    return Response.ok(new JaxbJob(serviceRegistry.getJob(id))).build();
  }
}
