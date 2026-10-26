package org.opencastproject.spike.mtls;

import io.vertx.core.http.HttpMethod;
import io.vertx.ext.web.Router;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

/**
 * Stands in for the services that are not ported yet: one route per path the inventory says is served (see
 * {@link Contract.Endpoint#served()}), answering 200. The permission rules of application.properties apply to these
 * routes like to real resources.
 */
@ApplicationScoped
public class StubRoutes {

  void register(@Observes Router router) {
    for (Contract.Endpoint e : Contract.read()) {
      if (e.startsWithVariable()) {
        continue;
      }
      for (Contract.Served served : e.served()) {
        var route = router.routeWithRegex(Contract.routeRegex(served.path()));
        if (!"*".equals(e.method())) {
          route.method(HttpMethod.valueOf(e.method()));
        }
        route.handler(ctx -> ctx.response().end("stub"));
      }
    }
  }
}
