package org.opencastproject.example.impl;

import org.opencastproject.example.ExampleService;

import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class ExampleServiceImpl implements ExampleService {

  @Override
  public String whoAnswers() {
    return "local implementation";
  }
}
