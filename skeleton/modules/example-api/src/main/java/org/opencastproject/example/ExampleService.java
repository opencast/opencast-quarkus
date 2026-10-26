package org.opencastproject.example;

/** Placeholder service API demonstrating the api / impl / remote split (ADR-0002). Delete with the example modules. */
public interface ExampleService {

  /** Returns the name of the node-local or remote implementation answering. */
  String whoAnswers();
}
