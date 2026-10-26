package org.opencastproject.serviceregistry.impl;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;

/** The same tests as ServiceRegistryJpaImplTest, on PostgreSQL (Dev Services start a container). */
@QuarkusTest
@TestProfile(PostgresProfile.class)
class ServiceRegistryJpaImplTestPostgresTest extends ServiceRegistryJpaImplTest {
}
