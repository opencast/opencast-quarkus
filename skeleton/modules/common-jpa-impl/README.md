# common-jpa-impl

Port of `opencast/modules/common-jpa-impl`: the JPA entities for jobs (`JpaJob`), the security model (`JpaUser`,
`JpaGroup`, `JpaOrganization`, `JpaRole`, `JpaUserReference`) and the service registry (`HostRegistrationJpaImpl`,
`ServiceRegistrationJpaImpl`, `DispatchLockJpaImpl`). Only the jakarta rename was applied, plus:

* `JpaJob.parentJob` had no association annotation (EclipseLink treated it as an implicit one-to-one, Hibernate rejects
  it): now `@ManyToOne`. `rootJob` was `@OneToOne`, but many jobs share one root and Hibernate would add a unique
  constraint: now `@ManyToOne`. This is a persistence mapping change; `serviceregistry-impl` (P0-8) made the same
  change in its own copy of `JpaJob`.
* `persistence.xml` (EclipseLink, OSGi data source, `create-tables`) is no longer part of the jar (ADR-0005: schema by
  Flyway, persistence units configured by the application). A copy for the unit test is in `src/test/resources`.

Overlap to resolve: `serviceregistry-impl` has its own, reworked copies of the job and service registry entities (package
`org.opencastproject.serviceregistry.impl.jpa`, entity names equal to the ones here). They must not be in the same
persistence unit. See `tasks/proposals/common-port.md`.
