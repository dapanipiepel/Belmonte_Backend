package com.belmonte.usuarios_service.security;

import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class PoliticaPassword {
    public static final int MIN_CARACTERES = 8;
    public static final int MAX_BYTES_UTF8 = 72;

    private PoliticaPassword() {}

    public static boolean esValida(String password) {
        return password != null
                && !password.isBlank()
                && password.length() >= MIN_CARACTERES
                && !excedeLimiteBytes(password);
    }

    public static boolean excedeLimiteBytes(String password) {
        return password != null
                && password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES_UTF8;
    }

    public static void exigirValida(String password, String mensaje) {
        if (!esValida(password)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, mensaje);
        }
    }

    public static void exigirLimiteBytesLogin(String password) {
        if (excedeLimiteBytes(password)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "La contrasena admite hasta " + MAX_BYTES_UTF8 + " bytes UTF-8");
        }
    }

    public static void exigirValidaEnArranque(String password, String mensaje) {
        if (!esValida(password)) {
            throw new IllegalStateException(mensaje);
        }
    }
}
