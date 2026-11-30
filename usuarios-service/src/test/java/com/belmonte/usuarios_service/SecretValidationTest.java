package com.belmonte.usuarios_service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.belmonte.usuarios_service.security.InternalApiAuthentication;
import com.belmonte.usuarios_service.security.SecretValidation;
import com.belmonte.usuarios_service.service.JwtService;
import org.junit.jupiter.api.Test;

class SecretValidationTest {

    private static final String VALID_SECRET = "prod-grade-secret-key-with-more-than-32-bytes-99";

    @Test
    void jwtServiceRejectsEmptyShortPlaceholderAndLowEntropySecrets() {
        assertThrows(IllegalStateException.class, () -> new JwtService(null, 60000));
        assertThrows(IllegalStateException.class, () -> new JwtService("   ", 60000));
        assertThrows(IllegalStateException.class, () -> new JwtService("short-11-ch", 60000));
        assertThrows(IllegalStateException.class, () -> new JwtService("x".repeat(31), 60000));
        assertThrows(IllegalStateException.class,
                () -> new JwtService("change-this-only-for-local-tests-change-this-key", 60000));
        assertThrows(IllegalStateException.class,
                () -> new JwtService("a".repeat(48), 60000));
        assertDoesNotThrow(() -> new JwtService(VALID_SECRET, 60000));
    }

    @Test
    void internalApiAuthenticationRejectsWeakOrPlaceholderSecrets() {
        assertThrows(IllegalStateException.class, () -> new InternalApiAuthentication(null));
        assertThrows(IllegalStateException.class, () -> new InternalApiAuthentication(""));
        assertThrows(IllegalStateException.class, () -> new InternalApiAuthentication("short-secret-13"));
        assertThrows(IllegalStateException.class,
                () -> new InternalApiAuthentication("change-this-only-for-local-tests-internal-key"));
        assertThrows(IllegalStateException.class,
                () -> new InternalApiAuthentication("placeholder-secret-value-over-32-bytes-long"));
        assertThrows(IllegalStateException.class,
                () -> new InternalApiAuthentication("0".repeat(40)));
        assertDoesNotThrow(() -> new InternalApiAuthentication(VALID_SECRET));
    }

    @Test
    void enforcesMinimum32BytesBeforeHashing() {
        assertThrows(IllegalStateException.class,
                () -> SecretValidation.requireStrongSecret("jwt.secret", "0123456789abcdef0123456789abcde"));
        assertDoesNotThrow(
                () -> SecretValidation.requireStrongSecret("jwt.secret", "0123456789abcdef0123456789abcdef"));
    }
}
