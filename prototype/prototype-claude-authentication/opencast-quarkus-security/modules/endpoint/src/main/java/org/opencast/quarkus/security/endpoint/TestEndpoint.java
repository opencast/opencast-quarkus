package org.opencast.quarkus.security.endpoint;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.SecurityContext;

@Path("/api")
public class TestEndpoint {

    @GET
    @Path("/info/me")
    public String me(@Context SecurityContext securityContext) {
        return securityContext.getUserPrincipal().getName();
    }

    @GET
    @Path("/greeting")
    public String greeting() {
        return "hello";
    }

}
