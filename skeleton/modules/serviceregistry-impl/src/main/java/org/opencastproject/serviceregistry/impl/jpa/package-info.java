/**
 * Entities of the service registry and the job queue. In the old code base the job and registration entities lived in
 * {@code common-jpa-impl}; they belong to the registry, so they are ported here without any organisation column
 * (ADR-0005), with {@link java.time.Instant} times and Flyway-owned sequences.
 */
package org.opencastproject.serviceregistry.impl.jpa;
