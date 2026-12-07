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

import static org.opencastproject.util.MimeTypes.getMimeType;
import static org.opencastproject.util.RestUtil.R.ok;
import static org.opencastproject.util.RestUtil.fileResponse;
import static org.opencastproject.util.RestUtil.partialFileResponse;

import org.opencastproject.util.MimeTypes;
import org.opencastproject.util.NotFoundException;
import org.opencastproject.util.UnknownFileTypeException;
import org.opencastproject.workingfilerepository.api.WorkingFileRepository;

import org.apache.commons.lang3.StringUtils;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.util.Optional;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * The read side of the working file repository REST API. Served twice (ADR-0006): under {@code /files} (external:
 * URLs in media packages are followed by players and clients) by {@link WorkingFileRepositoryRestEndpoint}, and under
 * {@code /internal/files} (node-to-node) by {@link WorkingFileRepositoryInternalEndpoint}. HEAD is answered by the
 * framework from the GET methods.
 */
public abstract class WorkingFileRepositoryReadEndpoint {

  private static final Logger logger = LoggerFactory.getLogger(WorkingFileRepositoryReadEndpoint.class);

  @Inject
  WorkingFileRepositoryImpl repo;

  /**
   * Maps {@link NotFoundException} to 404 with the body of the old REST publisher ("The resource you requested does not
   * exist.", recorded from the reference); declared in each concrete resource class (a mapper cannot live here).
   */
  static Response notFoundResponse() {
    return Response.status(Response.Status.NOT_FOUND).entity("The resource you requested does not exist.")
        .type(MediaType.TEXT_PLAIN).build();
  }

  @GET
  @Path(WorkingFileRepository.MEDIAPACKAGE_PATH_PREFIX + "{mediaPackageID}/{mediaPackageElementID}")
  public Response restGet(@PathParam("mediaPackageID") final String mediaPackageID,
          @PathParam("mediaPackageElementID") final String mediaPackageElementID,
          @HeaderParam("If-None-Match") String ifNoneMatch) throws NotFoundException {
    // Check the If-None-Match header first
    String md5 = null;
    try {
      md5 = repo.getMediaPackageElementDigest(mediaPackageID, mediaPackageElementID);
      if (StringUtils.isNotBlank(ifNoneMatch) && md5.equals(ifNoneMatch)) {
        return Response.notModified(md5).build();
      }
    } catch (IOException e) {
      logger.warn("Error reading digest of {}/{}", mediaPackageID, mediaPackageElementID);
    }
    try {
      String contentType;
      File file = repo.getFile(mediaPackageID, mediaPackageElementID);
      try {
        contentType = MimeTypes.fromString(file.getPath()).toString();
      } catch (UnknownFileTypeException e) {
        contentType = "application/octet-stream";
      }
      try {
        return ok(
            repo.get(mediaPackageID, mediaPackageElementID),
            contentType,
            Optional.of(file.length()),
            Optional.empty());
      } catch (IOException e) {
        throw new NotFoundException();
      }
    } catch (IllegalStateException e) {
      logger.error("Unable to provide element '{}' from mediapackage '{}'", mediaPackageElementID,
              mediaPackageID, e);
      return Response.status(Response.Status.INTERNAL_SERVER_ERROR).build();
    }
  }

  @GET
  @Path(WorkingFileRepository.MEDIAPACKAGE_PATH_PREFIX + "{mediaPackageID}/{mediaPackageElementID}/{fileName}")
  public Response restGet(@PathParam("mediaPackageID") String mediaPackageID,
          @PathParam("mediaPackageElementID") String mediaPackageElementID, @PathParam("fileName") String fileName,
          @HeaderParam("If-None-Match") String ifNoneMatch, @HeaderParam("Range") String range)
          throws NotFoundException {
    String md5 = null;
    // Check the If-None-Match header first
    try {
      md5 = repo.getMediaPackageElementDigest(mediaPackageID, mediaPackageElementID);
      if (StringUtils.isNotBlank(ifNoneMatch) && md5.equals(ifNoneMatch)) {
        return Response.notModified(md5).build();
      }
    } catch (IOException e) {
      logger.warn("Error reading digest of {}/{}/{}", mediaPackageID, mediaPackageElementID, fileName);
    }

    try {
      if (StringUtils.isNotBlank(range)) {
        logger.debug("trying to retrieve range: {}", range);
        return partialFileResponse(repo.getFile(mediaPackageID, mediaPackageElementID), getMimeType(fileName),
                Optional.of(fileName), range).tag(md5).build();

      } else {
        // No If-Non-Match header provided, or the file changed in the meantime
        return fileResponse(repo.getFile(mediaPackageID, mediaPackageElementID), getMimeType(fileName),
                Optional.of(fileName)).tag(md5).build();
      }
    } catch (NotFoundException e) {
      throw e;
    } catch (Exception e) {
      logger.error("Unable to provide element '{}' from mediapackage '{}'", mediaPackageElementID,
              mediaPackageID, e);
      return Response.status(Response.Status.INTERNAL_SERVER_ERROR).build();
    }
  }

  @GET
  @Path(WorkingFileRepository.COLLECTION_PATH_PREFIX + "{collectionId}/{fileName}")
  public Response restGetFromCollection(@PathParam("collectionId") String collectionId,
          @PathParam("fileName") String fileName) throws NotFoundException {
    return fileResponse(repo.getFileFromCollection(collectionId, fileName), getMimeType(fileName),
            Optional.of(fileName)).build();
  }

  @GET
  @Path("/collectionuri/{collectionID}/{fileName}")
  public Response restGetCollectionUri(@PathParam("collectionID") String collectionId,
          @PathParam("fileName") String fileName) {
    URI uri = repo.getCollectionURI(collectionId, fileName);
    return Response.ok(uri.toString()).build();
  }

  @GET
  @Path("/uri/{mediaPackageID}/{mediaPackageElementID}")
  public Response restGetUri(@PathParam("mediaPackageID") String mediaPackageID,
          @PathParam("mediaPackageElementID") String mediaPackageElementID) {
    URI uri = repo.getURI(mediaPackageID, mediaPackageElementID);
    return Response.ok(uri.toString()).build();
  }

  @GET
  @Path("/uri/{mediaPackageID}/{mediaPackageElementID}/{fileName}")
  public Response restGetUri(@PathParam("mediaPackageID") String mediaPackageID,
          @PathParam("mediaPackageElementID") String mediaPackageElementID, @PathParam("fileName") String fileName) {
    URI uri = repo.getURI(mediaPackageID, mediaPackageElementID, fileName);
    return Response.ok(uri.toString()).build();
  }

  @SuppressWarnings("unchecked")
  @GET
  @Produces(MediaType.APPLICATION_JSON)
  @Path("/list/{collectionId}.json")
  public Response restGetCollectionContents(@PathParam("collectionId") String collectionId)
          throws NotFoundException {
    URI[] uris = repo.getCollectionContents(collectionId);
    JSONArray jsonArray = new JSONArray();
    for (URI uri : uris) {
      jsonArray.add(uri.toString());
    }
    return Response.ok(jsonArray.toJSONString()).build();
  }

  @SuppressWarnings("unchecked")
  @GET
  @Produces(MediaType.APPLICATION_JSON)
  @Path("storage")
  public Response restGetTotalStorage() {
    long total = repo.getTotalSpace().get();
    long usable = repo.getUsableSpace().get();
    long used = repo.getUsedSpace().get();
    String summary = repo.getDiskSpace();
    JSONObject json = new JSONObject();
    json.put("size", total);
    json.put("usable", usable);
    json.put("used", used);
    json.put("summary", summary);
    return Response.ok(json.toJSONString()).build();
  }

  @GET
  @Produces(MediaType.TEXT_PLAIN)
  @Path("/baseUri")
  public Response restGetBaseUri() {
    return Response.ok(repo.getBaseUri().toString()).build();
  }
}
