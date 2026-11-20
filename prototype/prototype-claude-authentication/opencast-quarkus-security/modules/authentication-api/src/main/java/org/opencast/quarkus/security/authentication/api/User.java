package org.opencast.quarkus.security.authentication.api;

import java.util.Set;

/**
 * A user of the current tenant, as other modules see it.
 *
 * <p>
 * The implementation is the {@code JpaUser} entity in the shared core folder, because
 * quarkus-security-jpa only accepts its {@code @UserDefinition} from the application's own
 * classes. Modules work against this interface only. The password hash is deliberately not part of
 * it.
 */
public interface User {

    String getUsername();

    String getEmail();

    String getFirstName();

    String getLastName();

    Set<String> getRoles();
}
