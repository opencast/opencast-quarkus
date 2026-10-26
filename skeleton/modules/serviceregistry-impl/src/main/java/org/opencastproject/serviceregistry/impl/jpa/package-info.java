/**
 * Entities of the service registry and the job queue. In the old code base the job and registration entities lived in
 * {@code common-jpa-impl}; they belong to the registry, so they are ported here, without the {@code implements
 * HostRegistration / ServiceRegistration} clauses (TEMPORARY, add them back once {@code common} provides the
 * interfaces) and without any organisation column (ADR-0005).
 */
package org.opencastproject.serviceregistry.impl.jpa;
