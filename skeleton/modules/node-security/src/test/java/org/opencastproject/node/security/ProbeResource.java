package org.opencastproject.node.security;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.SecurityContext;

@Path("/")
@Produces(MediaType.TEXT_PLAIN)
public class ProbeResource {

  @Context
  SecurityContext security;

  @GET
  @Path("internal/whoami")
  public String whoami() {
    return security.getUserPrincipal().getName() + " node=" + security.isUserInRole(NodeRoleAugmentor.ROLE);
  }

  @GET
  @Path("external/hello")
  public String hello() {
    return "hello";
  }
}
