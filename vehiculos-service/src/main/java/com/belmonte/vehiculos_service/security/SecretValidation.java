package com.belmonte.vehiculos_service.security;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

public final class SecretValidation {
    public static final int MIN_SECRET_BYTES = 32;
    private static final int MIN_DISTINCT_BYTES = 4;
    private static final List<String> PLACEHOLDER_PREFIXES = List.of(
            "change-this",
            "changeme",
            "replace-me",
            "replace_me",
            "default-",
            "placeholder"
    );

    private SecretValidation() {}

    public static String requireStrongSecret(String propertyName, String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(propertyName + " es obligatorio y no puede estar vacio");
        }
        String normalized = secret.trim().toLowerCase(Locale.ROOT);
        for (String prefix : PLACEHOLDER_PREFIXES) {
            if (normalized.startsWith(prefix) || normalized.contains("change-this-only-for-local-tests")) {
                throw new IllegalStateException(
                        propertyName + " no puede usar un valor placeholder inseguro");
            }
        }
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    propertyName + " debe tener al menos " + MIN_SECRET_BYTES + " bytes (256 bits)");
        }
        if (countDistinctBytes(bytes) < MIN_DISTINCT_BYTES) {
            throw new IllegalStateException(
                    propertyName + " no cumple con la entropia minima requerida");
        }
        return secret;
    }

    private static int countDistinctBytes(byte[] bytes) {
        boolean[] seen = new boolean[256];
        int distinct = 0;
        for (byte value : bytes) {
            int unsigned = value & 0xFF;
            if (!seen[unsigned]) {
                seen[unsigned] = true;
                distinct++;
            }
        }
        return distinct;
    }
}
