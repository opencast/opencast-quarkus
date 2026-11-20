package org.opencast.quarkus.security.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.wildfly.security.password.PasswordFactory;
import org.wildfly.security.password.WildFlyElytronPasswordProvider;
import org.wildfly.security.password.interfaces.BCryptPassword;
import org.wildfly.security.password.util.ModularCrypt;

class JpaUserTest {

    @Test
    void setPlainPasswordStoresVerifiableBcryptHash() throws Exception {
        JpaUser user = new JpaUser();
        user.setPlainPassword("s3cret");

        assertTrue(user.password.startsWith("$2a$10$"), user.password);
        assertEquals(60, user.password.length());
        assertTrue(matches(user.password, "s3cret"));
        assertFalse(matches(user.password, "wrong"));
    }

    @Test
    void exposesRolesAsSet() {
        JpaUser user = new JpaUser();
        user.roles = "user, admin";
        assertEquals(java.util.Set.of("user", "admin"), user.getRoles());
    }

    private static boolean matches(String bcryptHash, String plainPassword) throws Exception {
        PasswordFactory factory = PasswordFactory.getInstance(BCryptPassword.ALGORITHM_BCRYPT,
                new WildFlyElytronPasswordProvider());
        BCryptPassword stored = (BCryptPassword) factory.translate(ModularCrypt.decode(bcryptHash));
        return factory.verify(stored, plainPassword.toCharArray());
    }
}
