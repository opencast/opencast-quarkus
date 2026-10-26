package org.opencastproject.spike.mtls;

import io.quarkus.tls.TlsConfiguration;
import io.quarkus.tls.TlsConfigurationRegistry;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.SecurityContext;
import jakarta.ws.rs.core.Context;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

/**
 * Demonstration endpoints. {@code /spike/internal/*} is node-only (see application.properties), {@code /spike/external/*}
 * is open. {@code call-peer} is the "remote proxy" side: it calls another node with this node's client certificate.
 */
@Path("/spike")
@Produces(MediaType.TEXT_PLAIN)
public class SpikeResource {

  @Inject
  TlsConfigurationRegistry registry;

  @Context
  SecurityContext security;

  @GET
  @Path("internal/whoami")
  public String whoami() {
    return security.getUserPrincipal().getName();
  }

  @GET
  @Path("external/hello")
  public String hello() {
    return "hello";
  }

  /**
   * Calls {@code url} and returns "status:body" (or "error:..." if the TLS handshake fails).
   * {@code withCert=false} presents no client certificate.
   */
  @POST
  @Path("external/call-peer")
  public String callPeer(@QueryParam("url") String url, @QueryParam("withCert") @jakarta.ws.rs.DefaultValue("true")
      boolean withCert) throws Exception {
    TlsConfiguration tls = registry.get("node").orElseThrow();
    SSLContext ssl;
    if (withCert) {
      ssl = tls.createSSLContext();
    } else {
      var trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
      trust.init(tls.getTrustStore());
      ssl = SSLContext.getInstance("TLS");
      ssl.init(null, trust.getTrustManagers(), null);
    }
    var client = HttpClient.newBuilder().sslContext(ssl).build();
    try {
      var response = client.send(HttpRequest.newBuilder(URI.create(url)).GET().build(),
          HttpResponse.BodyHandlers.ofString());
      return response.statusCode() + ":" + response.body();
    } catch (java.io.IOException e) {
      return "error:" + e.getClass().getSimpleName();
    }
  }
}
