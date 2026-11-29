package com.belmonte.usuarios_service.security;

import java.time.OffsetDateTime;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

public record IdentidadSesion(Long usuarioId, String sesionId, OffsetDateTime jwtExpiraEn) {

    public static IdentidadSesion actual() {
        return desde(SecurityContextHolder.getContext().getAuthentication());
    }

    public static IdentidadSesion desde(Authentication authentication) {
        if (authentication == null || !(authentication.getDetails() instanceof IdentidadSesion identidad)
                || identidad.usuarioId() == null || identidad.usuarioId() <= 0
                || identidad.sesionId() == null || identidad.sesionId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion invalida");
        }
        return identidad;
    }
}
