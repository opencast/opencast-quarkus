package org.opencast.quarkus.security.core;

import io.quarkus.elytron.security.common.BcryptUtil;
import io.quarkus.security.jpa.Password;
import io.quarkus.security.jpa.PasswordType;
import io.quarkus.security.jpa.Roles;
import io.quarkus.security.jpa.UserDefinition;
import io.quarkus.security.jpa.Username;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.opencast.quarkus.security.authentication.api.User;

/**
 * JPA implementation of the {@link User} API: a user of one tenant. Every tenant database has its own {@code users} table
 * (docker-testing-setup/db/tenant/01-schema.sql next to the project).
 *
 * <p>
 * Lives in core (compiled into every distribution) rather than in a library module, because
 * quarkus-security-jpa only reads {@code @UserDefinition} from the application's own classes; from a
 * dependency jar it is silently ignored and no login provider is generated. Other modules use the
 * {@link User} interface from authentication-api instead of this class.
 *
 * <p>
 * Keep the default entity name ({@code JpaUser}): quarkus-security-jpa builds its login query from
 * the class name and ignores a custom {@code @Entity(name = ...)}.
 */
@Entity
@Table(name = "users") // "user" is a reserved word in PostgreSQL
@UserDefinition
public class JpaUser implements User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    public Long id;

    @Username
    @Column(name = "username", nullable = false, unique = true, length = 64)
    public String username;

    @Column(name = "email", nullable = false, length = 255)
    public String email;

    /**
     * bcrypt hash of the password in modular crypt format ({@code $2a$10$...}), never the plain
     * password. Set it with {@link #setPlainPassword(String)}. quarkus-security-jpa verifies it as
     * modular crypt format ({@link PasswordType#MCF}).
     */
    @Password(PasswordType.MCF)
    @Column(name = "password", nullable = false, length = 60)
    public String password;

    @Column(name = "first_name", length = 100)
    public String firstName;

    @Column(name = "last_name", length = 100)
    public String lastName;

    /**
     * Roles of the user, comma separated (e.g. {@code ROLE_ADMIN} or {@code ROLE_USER,ROLE_EDITOR}).
     * quarkus-security-jpa splits the value at commas.
     */
    @Roles
    @Column(name = "roles", nullable = false, length = 255)
    public String roles;

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public String getEmail() {
        return email;
    }

    @Override
    public String getFirstName() {
        return firstName;
    }

    @Override
    public String getLastName() {
        return lastName;
    }

    @Override
    public Set<String> getRoles() {
        if (roles == null || roles.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(roles.split(",")).map(String::trim).filter(r -> !r.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    /** Hashes the plain password with {@link BcryptUtil#bcryptHash(String)} and stores the hash. */
    public void setPlainPassword(String plainPassword) {
        this.password = BcryptUtil.bcryptHash(plainPassword);
    }
}
