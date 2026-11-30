package com.belmonte.usuarios_service.security;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class ReutilizacionTokenRotadoException extends ResponseStatusException {
    public ReutilizacionTokenRotadoException() {
        super(HttpStatus.UNAUTHORIZED, "Sesion revocada o vencida");
    }
}
