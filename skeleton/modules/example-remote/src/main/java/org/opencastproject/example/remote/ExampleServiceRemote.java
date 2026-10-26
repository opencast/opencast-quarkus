package org.opencastproject.example.remote;

import org.opencastproject.example.ExampleService;

import jakarta.enterprise.context.ApplicationScoped;

/** Stands in for a proxy that finds its target through the service registry (ADR-0006). */
@ApplicationScoped
public class ExampleServiceRemote implements ExampleService {

  @Override
  public String whoAnswers() {
    return "remote proxy";
  }
}
