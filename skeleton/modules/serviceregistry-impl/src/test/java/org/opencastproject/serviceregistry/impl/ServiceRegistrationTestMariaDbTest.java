package org.opencastproject.serviceregistry.impl;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;

/** The same tests as ServiceRegistrationTest, on MariaDB (Dev Services start a container). */
@QuarkusTest
@TestProfile(MariaDbProfile.class)
class ServiceRegistrationTestMariaDbTest extends ServiceRegistrationTest {
}
