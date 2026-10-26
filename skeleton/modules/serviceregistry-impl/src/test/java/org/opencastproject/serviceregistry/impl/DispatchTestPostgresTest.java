package org.opencastproject.serviceregistry.impl;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;

/** The same tests as DispatchTest, on PostgreSQL (Dev Services start a container). */
@QuarkusTest
@TestProfile(PostgresProfile.class)
class DispatchTestPostgresTest extends DispatchTest {
}
