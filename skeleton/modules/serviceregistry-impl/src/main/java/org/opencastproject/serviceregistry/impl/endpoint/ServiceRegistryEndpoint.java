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

package org.opencastproject.serviceregistry.impl.endpoint;

import static org.apache.commons.lang3.StringUtils.isBlank;
import static org.apache.commons.lang3.StringUtils.isNotBlank;
import static org.opencastproject.serviceregistry.impl.endpoint.StatusCodes.SC_BAD_REQUEST;
import static org.opencastproject.serviceregistry.impl.endpoint.StatusCodes.SC_CREATED;
import static org.opencastproject.serviceregistry.impl.endpoint.StatusCodes.SC_INTERNAL_SERVER_ERROR;
import static org.opencastproject.serviceregistry.impl.endpoint.StatusCodes.SC_NOT_FOUND;
import static org.opencastproject.serviceregistry.impl.endpoint.StatusCodes.SC_NO_CONTENT;
import static org.opencastproject.serviceregistry.impl.endpoint.StatusCodes.SC_OK;
import static org.opencastproject.serviceregistry.impl.endpoint.StatusCodes.SC_SERVICE_UNAVAILABLE;

import org.opencastproject.security.api.SecurityService;
import org.opencastproject.serviceregistry.api.JaxbServiceHealth;
import org.opencastproject.serviceregistry.api.JaxbServiceRegistration;
import org.opencastproject.serviceregistry.api.JaxbServiceRegistrationList;
import org.opencastproject.serviceregistry.api.ServiceRegistration;
import org.opencastproject.serviceregistry.api.ServiceRegistry;
import org.opencastproject.serviceregistry.api.ServiceRegistryException;
import org.opencastproject.serviceregistry.api.ServiceState;
import org.opencastproject.serviceregistry.ext.RegisteredService;
import org.opencastproject.util.NotFoundException;
import org.opencastproject.util.doc.rest.RestParameter;
import org.opencastproject.util.doc.rest.RestParameter.Type;
import org.opencastproject.util.doc.rest.RestQuery;
import org.opencastproject.util.doc.rest.RestResponse;
import org.opencastproject.util.doc.rest.RestService;

import org.apache.commons.lang3.StringUtils;

import jakarta.inject.Inject;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;

import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

/**
 * The external part of the service registry's REST API: what ops scripts, the Admin UI and capture agents call.
 * The endpoints the nodes call among each other are in {@link ServiceRegistryInternalEndpoint}, below
 * {@code /internal/services} (ADR-0006).
 */
@Path("/services")
@RegisteredService(type = "org.opencastproject.serviceregistry", path = "/services")
@RestService(
    name = "serviceregistry",
    title = "Service Registry",
    notes = { "All paths above are relative to the REST endpoint base" },
    abstractText = "Provides registration and management functions for servers and services in this Opencast instance "
        + "or cluster.")
public class ServiceRegistryEndpoint {

  @Inject
  ServiceRegistry serviceRegistry;

  @Inject
  SecurityService securityService;


  @POST
  @Path("sanitize")
  @RestQuery(
      name = "sanitize",
      description = "Sets the given service to NORMAL state",
      returnDescription = "No content",
      restParameters = {
          @RestParameter(name = "serviceType", isRequired = true, description = "The service type identifier",
              type = Type.STRING, defaultValue = ""),
          @RestParameter(name = "host", isRequired = true, description = "The host providing the service, "
              + "including the http(s) protocol", type = Type.STRING, defaultValue = "")
      },
      responses = {
          @RestResponse(responseCode = SC_NO_CONTENT, description = "The service was successfully sanitized"),
          @RestResponse(responseCode = SC_NOT_FOUND,
              description = "No service of that type on that host is registered.")
      })
  public Response sanitize(@FormParam("serviceType") String serviceType, @FormParam("host") String host)
          throws NotFoundException {
    serviceRegistry.sanitize(serviceType, host);
    return Response.status(Status.NO_CONTENT).build();
  }


  @POST
  @Path("maintenance")
  @RestQuery(
      name = "maintenance",
      description = "Sets the maintenance status for a server in the cluster.",
      returnDescription = "No content.",
      restParameters = {
          @RestParameter(name = "host", isRequired = true, type = Type.STRING,
              description = "The host name, including the http(s) protocol"),
          @RestParameter(name = "maintenance", isRequired = true, type = Type.BOOLEAN,
              description = "Whether this host should be put into maintenance mode (true) or not")
      }, responses = {
          @RestResponse(responseCode = SC_NO_CONTENT, description = "The host was registered successfully"),
          @RestResponse(responseCode = SC_NOT_FOUND, description = "Host not found")
      })
  public Response setMaintenanceMode(@FormParam("host") String host, @FormParam("maintenance") boolean maintenance)
          throws NotFoundException {
    try {
      serviceRegistry.setMaintenanceStatus(host, maintenance);
      return Response.status(Status.NO_CONTENT).build();
    } catch (ServiceRegistryException e) {
      throw new WebApplicationException(e);
    }
  }


  @GET
  @Path("available.xml")
  @Produces(MediaType.TEXT_XML)
  @RestQuery(
      name = "availableasxml",
      description = "Lists available services by service type identifier, ordered by load.",
      returnDescription = "The services list as XML",
      restParameters = {
          @RestParameter(name = "serviceType", isRequired = false, type = Type.STRING,
              description = "The service type identifier")
      },
      responses = {
          @RestResponse(responseCode = SC_OK, description = "Returned the available services."),
          @RestResponse(responseCode = SC_BAD_REQUEST, description = "No service type specified, bad request.")
      })
  public Response getAvailableServicesAsXml(@QueryParam("serviceType") String serviceType) {

    if (isBlank(serviceType)) {
      throw new WebApplicationException(
          Response.status(Status.BAD_REQUEST).entity("Service type must be specified").build());
    }

    Map<String, String> properties = securityService.getOrganization().getProperties();

    JaxbServiceRegistrationList registrations = new JaxbServiceRegistrationList();
    try {
      for (ServiceRegistration reg : serviceRegistry.getServiceRegistrationsByLoad(serviceType)) {
        JaxbServiceRegistration jaxbReg = new JaxbServiceRegistration(reg);
        URL internalHostUrl = URI.create(jaxbReg.getHost()).toURL();
        String tenantSpecificHost = StringUtils.trimToNull(properties.get("org.opencastproject.host."
            + internalHostUrl.getHost()));
        if (StringUtils.isNotBlank(tenantSpecificHost)) {
          jaxbReg.setHost(tenantSpecificHost);
        }
        registrations.add(jaxbReg);
      }
      return Response.ok(registrations).build();
    } catch (ServiceRegistryException | MalformedURLException | IllegalArgumentException e) {
      throw new WebApplicationException(e);
    }
  }


  @GET
  @Path("available.json")
  @Produces(MediaType.APPLICATION_JSON)
  @RestQuery(
      name = "availableasjson",
      description = "Lists available services by service type identifier, ordered by load.",
      returnDescription = "The services list as JSON",
      restParameters = {
          @RestParameter(name = "serviceType", isRequired = false, type = Type.STRING,
              description = "The service type identifier")
      },
      responses = {
          @RestResponse(responseCode = SC_OK, description = "Returned the available services."),
          @RestResponse(responseCode = SC_BAD_REQUEST, description = "No service type specified, bad request.")
      })
  public Response getAvailableServicesAsJson(@QueryParam("serviceType") String serviceType) {
    return getAvailableServicesAsXml(serviceType);
  }


  @GET
  @Path("health.json")
  @Produces(MediaType.APPLICATION_JSON)
  @RestQuery(
      name = "health",
      description = "Checks the status of the registered services",
      returnDescription = "Returns a count of healthy, warning and error services",
      restParameters = {
          @RestParameter(name = "serviceType", isRequired = false, type = Type.STRING,
              description = "The service type identifier"),
          @RestParameter(name = "host", isRequired = false, type = Type.STRING,
              description = "The host, including the http(s) protocol")
      }, responses = {
          @RestResponse(responseCode = SC_OK, description = "Service states returned"),
          @RestResponse(responseCode = SC_NOT_FOUND,
              description = "No service of that type on that host is registered."),
          @RestResponse(responseCode = SC_SERVICE_UNAVAILABLE,
              description = "An error has occurred during stats processing")
      })
  public Response getHealthStatusAsJson(@QueryParam("serviceType") String serviceType, @QueryParam("host") String host)
          throws NotFoundException {
    return getHealthStatus(serviceType, host);
  }


  @GET
  @Path("health.xml")
  @Produces(MediaType.APPLICATION_XML)
  @RestQuery(
      name = "health",
      description = "Checks the status of the registered services",
      returnDescription = "Returns a count of healthy, warning and error services",
      restParameters = {
          @RestParameter(name = "serviceType", isRequired = false, type = Type.STRING,
              description = "The service type identifier"),
          @RestParameter(name = "host", isRequired = false, type = Type.STRING,
              description = "The host, including the http(s) protocol")
      },
      responses = {
          @RestResponse(responseCode = SC_OK, description = "Service states returned"),
          @RestResponse(responseCode = SC_NOT_FOUND,
              description = "No service of that type on that host is registered."),
          @RestResponse(responseCode = SC_SERVICE_UNAVAILABLE,
              description = "An error has occurred during stats processing")
      })
  public Response getHealthStatus(@QueryParam("serviceType") String serviceType, @QueryParam("host") String host)
          throws NotFoundException {
    try {
      List<ServiceRegistration> services = null;
      if (isNotBlank(serviceType) && isNotBlank(host)) {
        // This is a request for one specific service. Return it, or SC_NOT_FOUND if not found
        ServiceRegistration reg = serviceRegistry.getServiceRegistration(serviceType, host);
        if (reg == null) {
          throw new NotFoundException();
        }

        services = new LinkedList<ServiceRegistration>();
        services.add(reg);
      } else if (isBlank(serviceType) && isBlank(host)) {
        // This is a request for all service registrations
        services = serviceRegistry.getServiceRegistrations();
      } else if (isNotBlank(serviceType)) {
        // This is a request for all service registrations of a particular type
        services = serviceRegistry.getServiceRegistrationsByType(serviceType);
      } else if (isNotBlank(host)) {
        // This is a request for all service registrations of a particular host
        services = serviceRegistry.getServiceRegistrationsByHost(host);
      }

      int healthy = 0;
      int warning = 0;
      int error = 0;
      for (ServiceRegistration reg : services) {
        if (ServiceState.NORMAL == reg.getServiceState()) {
          healthy++;
        } else if (ServiceState.WARNING == reg.getServiceState()) {
          warning++;
        } else if (ServiceState.ERROR == reg.getServiceState()) {
          error++;
        } else {
          error++;
        }
      }
      JaxbServiceHealth stats = new JaxbServiceHealth(healthy, warning, error);
      return Response.ok(stats).build();
    } catch (ServiceRegistryException e) {
      throw new WebApplicationException(e);
    }
  }


  @GET
  @Path("services.xml")
  @Produces(MediaType.TEXT_XML)
  @RestQuery(
      name = "servicesasxml",
      description = "Returns a service registraton or list of available service registrations as XML.",
      returnDescription = "The services list as XML",
      restParameters = {
          @RestParameter(name = "serviceType", isRequired = false, type = Type.STRING,
              description = "The service type identifier"),
          @RestParameter(name = "host", isRequired = false, type = Type.STRING,
              description = "The host, including the http(s) protocol")
      },
      responses = {
          @RestResponse(responseCode = SC_OK, description = "Returned the available service."),
          @RestResponse(responseCode = SC_NOT_FOUND,
              description = "No service of that type on that host is registered.")
      })
  public JaxbServiceRegistrationList getRegistrationsAsXml(@QueryParam("serviceType") String serviceType,
          @QueryParam("host") String host) throws NotFoundException {
    JaxbServiceRegistrationList registrations = new JaxbServiceRegistrationList();
    try {
      if (isNotBlank(serviceType) && isNotBlank(host)) {
        // This is a request for one specific service. Return it, or SC_NOT_FOUND if not found
        ServiceRegistration reg = serviceRegistry.getServiceRegistration(serviceType, host);
        if (reg == null) {
          throw new NotFoundException();
        } else {
          return new JaxbServiceRegistrationList(new JaxbServiceRegistration(reg));
        }
      } else if (isBlank(serviceType) && isBlank(host)) {
        // This is a request for all service registrations
        for (ServiceRegistration reg : serviceRegistry.getServiceRegistrations()) {
          registrations.add(new JaxbServiceRegistration(reg));
        }
      } else if (isNotBlank(serviceType)) {
        // This is a request for all service registrations of a particular type
        for (ServiceRegistration reg : serviceRegistry.getServiceRegistrationsByType(serviceType)) {
          registrations.add(new JaxbServiceRegistration(reg));
        }
      } else if (isNotBlank(host)) {
        // This is a request for all service registrations of a particular host
        for (ServiceRegistration reg : serviceRegistry.getServiceRegistrationsByHost(host)) {
          registrations.add(new JaxbServiceRegistration(reg));
        }
      }
      return registrations;
    } catch (ServiceRegistryException e) {
      throw new WebApplicationException(e);
    }
  }


  @GET
  @Path("services.json")
  @Produces(MediaType.APPLICATION_JSON)
  @RestQuery(
      name = "servicesasjson",
      description = "Returns a service registraton or list of available service registrations as JSON.",
      returnDescription = "The services list as XML",
      restParameters = {
          @RestParameter(name = "serviceType", isRequired = false, type = Type.STRING,
              description = "The service type identifier"),
          @RestParameter(name = "host", isRequired = false, type = Type.STRING,
              description = "The host, including the http(s) protocol")
      },
      responses = {
          @RestResponse(responseCode = SC_OK, description = "Returned the available service."),
          @RestResponse(responseCode = SC_NOT_FOUND,
              description = "No service of that type on that host is registered.")
      })
  public JaxbServiceRegistrationList getRegistrationsAsJson(@QueryParam("serviceType") String serviceType,
          @QueryParam("host") String host) throws NotFoundException {
    return getRegistrationsAsXml(serviceType, host);
  }
}
