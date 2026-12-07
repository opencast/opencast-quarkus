package org.opencastproject.workflow.api;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;

@QuarkusTest
@TestProfile(PostgresProfile.class)
class WorkflowPersistencePostgresTest extends WorkflowPersistenceTest {
}
