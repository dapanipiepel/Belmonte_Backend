package com.belmonte.viajes_service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.belmonte.viajes_service.security.InternalApiAuthentication;
import com.belmonte.viajes_service.security.JwtAuthenticationFilter;
import com.belmonte.viajes_service.service.DispositivosUsuariosClient;
import com.belmonte.viajes_service.service.QrSigningKeyManager;
import java.io.InputStream;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class SecretValidationTest {

    private static final String VALID_SECRET = "prod-grade-secret-key-with-more-than-32-bytes-99";

    @Test
    void rejectsWeakEmptyAndPlaceholderSecretsAtStartup() {
        assertThrows(IllegalStateException.class, () -> new InternalApiAuthentication(null));
        assertThrows(IllegalStateException.class, () -> new InternalApiAuthentication("   "));
        assertThrows(IllegalStateException.class, () -> new InternalApiAuthentication("11-char-sec"));
        assertThrows(IllegalStateException.class,
                () -> new InternalApiAuthentication("change-this-only-for-local-tests-internal-key"));
        assertThrows(IllegalStateException.class,
                () -> new InternalApiAuthentication("a".repeat(32)));
        assertDoesNotThrow(() -> new InternalApiAuthentication(VALID_SECRET));

        assertThrows(IllegalStateException.class,
                () -> new JwtAuthenticationFilter("short-jwt-key", "http://127.0.0.1:8081", VALID_SECRET));
        assertThrows(IllegalStateException.class,
                () -> new JwtAuthenticationFilter("change-this-only-for-local-tests-change-this-key",
                        "http://127.0.0.1:8081", VALID_SECRET));
        assertThrows(IllegalStateException.class,
                () -> new JwtAuthenticationFilter(VALID_SECRET, "http://127.0.0.1:8081", "short-internal"));
        assertDoesNotThrow(
                () -> new JwtAuthenticationFilter(VALID_SECRET, "http://127.0.0.1:8081", VALID_SECRET));

        assertThrows(IllegalStateException.class,
                () -> new DispositivosUsuariosClient("http://127.0.0.1:8081", "short-secret", new ObjectMapper()));
    }

    @Test
    void oracleProfileRequiresConfiguredQrSigningKeyByDefaultAndFailsFastWhenMissing() throws Exception {
        Properties oracleProps = new Properties();
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("application-oracle.properties")) {
            oracleProps.load(in);
        }
        assertEquals("${QR_SIGNING_REQUIRE_CONFIGURED_KEY:true}",
                oracleProps.getProperty("qr.signing.require-configured-key"));

        assertThrows(IllegalStateException.class,
                () -> new QrSigningKeyManager("belmonte-qr-v1", "", "", true));
        assertThrows(IllegalStateException.class,
                () -> new QrSigningKeyManager("belmonte-qr-v1", "   ", "", true));
    }
}
