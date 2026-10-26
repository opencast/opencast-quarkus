package org.opencastproject.node.client;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.SecurityContext;

/** A node: /internal/** requires a client certificate (opencast-node-security), /external/** is open. */
@Path("/")
@Produces(MediaType.TEXT_PLAIN)
public class ProbeResource {

  @Context
  SecurityContext security;

  @Context
  HttpHeaders headers;

  @GET
  @Path("internal/svc/whoami")
  public String whoami() {
    return security.getUserPrincipal().getName();
  }

  @POST
  @Path("internal/svc/echo-header")
  public String echoHeader() {
    return String.valueOf(headers.getHeaderString("X-Opencast-Matterhorn-Organization"));
  }

  @GET
  @Path("external/hello")
  public String hello() {
    return "hello";
  }
}
