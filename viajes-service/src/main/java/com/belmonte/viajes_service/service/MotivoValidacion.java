package com.belmonte.viajes_service.service;

import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class MotivoValidacion {
    private MotivoValidacion() {}

    public static void validar(String motivo) {
        if (motivo == null) {
            return;
        }
        if (motivo.length() > 500
                || motivo.getBytes(StandardCharsets.UTF_8).length > 500) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Motivo excede 500 caracteres o 500 bytes UTF-8");
        }
    }
}
