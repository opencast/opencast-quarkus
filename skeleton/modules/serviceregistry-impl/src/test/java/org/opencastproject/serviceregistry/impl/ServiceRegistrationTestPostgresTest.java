package org.opencastproject.serviceregistry.impl;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;

/** The same tests as ServiceRegistrationTest, on PostgreSQL (Dev Services start a container). */
@QuarkusTest
@TestProfile(PostgresProfile.class)
class ServiceRegistrationTestPostgresTest extends ServiceRegistrationTest {
}
