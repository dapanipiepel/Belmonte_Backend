package com.belmonte.vehiculos_service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.belmonte.vehiculos_service.security.InternalApiAuthentication;
import com.belmonte.vehiculos_service.security.JwtAuthenticationFilter;
import org.junit.jupiter.api.Test;

class SecretValidationTest {

    private static final String VALID_SECRET = "prod-grade-secret-key-with-more-than-32-bytes-99";

    @Test
    void internalApiAuthenticationRejectsWeakAndPlaceholderSecrets() {
        assertThrows(IllegalStateException.class, () -> new InternalApiAuthentication(null));
        assertThrows(IllegalStateException.class, () -> new InternalApiAuthentication(""));
        assertThrows(IllegalStateException.class, () -> new InternalApiAuthentication("too-short-secret"));
        assertThrows(IllegalStateException.class,
                () -> new InternalApiAuthentication("change-this-only-for-local-tests-internal-key"));
        assertThrows(IllegalStateException.class,
                () -> new InternalApiAuthentication("z".repeat(32)));
        assertDoesNotThrow(() -> new InternalApiAuthentication(VALID_SECRET));
    }

    @Test
    void jwtFilterRejectsWeakAndPlaceholderSecrets() {
        assertThrows(IllegalStateException.class,
                () -> new JwtAuthenticationFilter("short-jwt", "http://127.0.0.1:8081", VALID_SECRET));
        assertThrows(IllegalStateException.class,
                () -> new JwtAuthenticationFilter("change-this-only-for-local-tests-change-this-key",
                        "http://127.0.0.1:8081", VALID_SECRET));
        assertThrows(IllegalStateException.class,
                () -> new JwtAuthenticationFilter(VALID_SECRET, "http://127.0.0.1:8081", "short-internal"));
        assertDoesNotThrow(
                () -> new JwtAuthenticationFilter(VALID_SECRET, "http://127.0.0.1:8081", VALID_SECRET));
    }
}
