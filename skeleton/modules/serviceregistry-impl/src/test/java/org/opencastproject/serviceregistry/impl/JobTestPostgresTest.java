package org.opencastproject.serviceregistry.impl;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;

/** The same tests as JobTest, on PostgreSQL (Dev Services start a container). */
@QuarkusTest
@TestProfile(PostgresProfile.class)
class JobTestPostgresTest extends JobTest {
}
