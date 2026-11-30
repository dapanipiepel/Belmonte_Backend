package com.belmonte.viajes_service.service;

import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class MotivoValidacion {
    public static final int MAX_ENTRADA = 500;
    public static final int MAX_PERSISTIDO = 700;

    private MotivoValidacion() {}

    public static void validar(String motivo) {
        if (motivo == null) {
            return;
        }
        if (motivo.length() > MAX_ENTRADA
                || motivo.getBytes(StandardCharsets.UTF_8).length > MAX_ENTRADA) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Motivo excede 500 caracteres o 500 bytes UTF-8");
        }
    }

    public static void validarPersistido(String motivoFinal) {
        if (motivoFinal == null) {
            return;
        }
        if (motivoFinal.length() > MAX_PERSISTIDO
                || motivoFinal.codePointCount(0, motivoFinal.length()) > MAX_PERSISTIDO) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Motivo final excede la longitud maxima de 700 caracteres");
        }
    }
}
