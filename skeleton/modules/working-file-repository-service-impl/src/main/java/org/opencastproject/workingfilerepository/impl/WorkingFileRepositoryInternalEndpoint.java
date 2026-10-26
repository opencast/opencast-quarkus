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

package org.opencastproject.workingfilerepository.impl;

import org.opencastproject.util.NotFoundException;
import org.opencastproject.workingfilerepository.api.WorkingFileRepository;

import org.apache.commons.io.IOUtils;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;
import org.jboss.resteasy.reactive.server.multipart.FormValue;
import org.jboss.resteasy.reactive.server.multipart.MultipartFormDataInput;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * Node-to-node endpoints of the working file repository below {@code /internal/files} (ADR-0006): all reads of
 * {@link WorkingFileRepositoryReadEndpoint} plus the writes, deletes, copy/move and collection management that are
 * not served on the external {@code /files} path. {@code /internal/**} requires a client certificate (node role).
 */
@Path("/internal/files")
@ApplicationScoped
public class WorkingFileRepositoryInternalEndpoint extends WorkingFileRepositoryReadEndpoint {

  private static final Logger logger = LoggerFactory.getLogger(WorkingFileRepositoryInternalEndpoint.class);

  @ServerExceptionMapper
  public Response notFound(NotFoundException e) {
    return notFoundResponse();
  }

  @POST
  @Produces(MediaType.TEXT_HTML)
  @Path(WorkingFileRepository.MEDIAPACKAGE_PATH_PREFIX + "{mediaPackageID}/{mediaPackageElementID}")
  public Response restPut(@PathParam("mediaPackageID") String mediaPackageID,
          @PathParam("mediaPackageElementID") String mediaPackageElementID, MultipartFormDataInput input)
          throws Exception {
    FormValue file = firstFile(input);
    if (file == null) {
      return Response.serverError().status(400).build();
    }
    try (InputStream in = Files.newInputStream(file.getFileItem().getFile())) {
      URI url = repo.put(mediaPackageID, mediaPackageElementID, file.getFileName(), in);
      return Response.ok(url.toString()).build();
    }
  }

  @POST
  @Produces(MediaType.TEXT_HTML)
  @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
  @Path(WorkingFileRepository.MEDIAPACKAGE_PATH_PREFIX + "{mediaPackageID}/{mediaPackageElementID}/{filename}")
  public Response restPutURLEncoded(@PathParam("mediaPackageID") String mediaPackageID,
          @PathParam("mediaPackageElementID") String mediaPackageElementID, @PathParam("filename") String filename,
          @FormParam("content") String content) throws Exception {
    // The form body is already decoded by the framework; the content is stored as UTF-8
    URI url = repo.put(mediaPackageID, mediaPackageElementID, filename,
            IOUtils.toInputStream(content, StandardCharsets.UTF_8));
    return Response.ok(url.toString()).build();
  }

  @POST
  @Produces(MediaType.TEXT_HTML)
  @Path(WorkingFileRepository.COLLECTION_PATH_PREFIX + "{collectionId}")
  public Response restPutInCollection(@PathParam("collectionId") String collectionId, MultipartFormDataInput input)
          throws Exception {
    FormValue file = firstFile(input);
    if (file == null) {
      return Response.serverError().status(400).build();
    }
    try (InputStream in = Files.newInputStream(file.getFileItem().getFile())) {
      URI url = repo.putInCollection(collectionId, file.getFileName(), in);
      return Response.ok(url.toString()).build();
    }
  }

  @DELETE
  @Path(WorkingFileRepository.MEDIAPACKAGE_PATH_PREFIX + "{mediaPackageID}/{mediaPackageElementID}")
  public Response restDelete(@PathParam("mediaPackageID") String mediaPackageID,
          @PathParam("mediaPackageElementID") String mediaPackageElementID) {
    try {
      if (repo.delete(mediaPackageID, mediaPackageElementID)) {
        return Response.ok().build();
      } else {
        return Response.status(Response.Status.NOT_FOUND).build();
      }
    } catch (Exception e) {
      logger.error("Unable to delete element '{}' from mediapackage '{}'", mediaPackageElementID,
              mediaPackageID, e);
      return Response.serverError().entity(e.getMessage()).build();
    }
  }

  @DELETE
  @Path(WorkingFileRepository.COLLECTION_PATH_PREFIX + "{collectionId}/{fileName}")
  public Response restDeleteFromCollection(@PathParam("collectionId") String collectionId,
          @PathParam("fileName") String fileName) {
    try {
      if (repo.deleteFromCollection(collectionId, fileName)) {
        return Response.noContent().build();
      } else {
        return Response.status(Response.Status.NOT_FOUND).build();
      }
    } catch (Exception e) {
      logger.error("Unable to delete element '{}' from collection '{}'", fileName, collectionId, e);
      return Response.serverError().entity(e.getMessage()).build();
    }
  }

  @DELETE
  @Path(WorkingFileRepository.COLLECTION_PATH_PREFIX + "cleanup/{collectionId}/{numberOfDays}")
  public Response restCleanupOldFilesFromCollection(@PathParam("collectionId") String collectionId,
          @PathParam("numberOfDays") long days) {
    try {
      if (repo.cleanupOldFilesFromCollection(collectionId, days)) {
        return Response.noContent().build();
      } else {
        return Response.status(Response.Status.NOT_FOUND).build();
      }
    } catch (Exception e) {
      logger.error("Unable to delete files older than '{}' days from collection '{}'",
              days, collectionId, e);
      return Response.serverError().entity(e.getMessage()).build();
    }
  }

  @DELETE
  @Path(WorkingFileRepository.COLLECTION_PATH_PREFIX + "cleanup/mediapackage/{numberOfDays}")
  public Response restCleanupOldFilesFromMediaPackage(@PathParam("numberOfDays") long days) {
    try {
      repo.cleanupOldFilesFromMediaPackage(days);
      return Response.noContent().build();
    } catch (Exception e) {
      return Response.serverError().entity(e.getMessage()).build();
    }
  }

  @POST
  @Path("/copy/{fromCollection}/{fromFileName}/{toMediaPackage}/{toMediaPackageElement}/{toFileName}")
  public Response restCopyTo(@PathParam("fromCollection") String fromCollection,
          @PathParam("fromFileName") String fromFileName, @PathParam("toMediaPackage") String toMediaPackage,
          @PathParam("toMediaPackageElement") String toMediaPackageElement, @PathParam("toFileName") String toFileName)
          throws NotFoundException {
    try {
      URI uri = repo.copyTo(fromCollection, fromFileName, toMediaPackage, toMediaPackageElement, toFileName);
      return Response.ok().entity(uri.toString()).build();
    } catch (java.io.IOException e) {
      logger.error("Unable to copy file '{}' from collection '{}' to mediapackage {}/{}",
              fromFileName, fromCollection, toMediaPackage, toMediaPackageElement, e);
      return Response.serverError().entity(e.getMessage()).build();
    }
  }

  @POST
  @Path("/move/{fromCollection}/{fromFileName}/{toMediaPackage}/{toMediaPackageElement}/{toFileName}")
  public Response restMoveTo(@PathParam("fromCollection") String fromCollection,
          @PathParam("fromFileName") String fromFileName, @PathParam("toMediaPackage") String toMediaPackage,
          @PathParam("toMediaPackageElement") String toMediaPackageElement, @PathParam("toFileName") String toFileName)
          throws NotFoundException {
    try {
      URI uri = repo.moveTo(fromCollection, fromFileName, toMediaPackage, toMediaPackageElement, toFileName);
      return Response.ok().entity(uri.toString()).build();
    } catch (java.io.IOException e) {
      logger.error("Unable to move file '{}' from collection '{}' to mediapackage {}/{}",
              fromFileName, fromCollection, toMediaPackage, toMediaPackageElement, e);
      return Response.serverError().entity(e.getMessage()).build();
    }
  }

  /** The first part that is a file, whatever its form field name is (as the former streaming parser did). */
  private static FormValue firstFile(MultipartFormDataInput input) {
    for (var values : input.getValues().values()) {
      for (FormValue value : values) {
        if (value.isFileItem()) {
          return value;
        }
      }
    }
    return null;
  }
}
