package com.belmonte.usuarios_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;

@Schema(description = "Respuesta de autenticación o renovación de sesión con token JWT")
public record AuthSesionResponse(
        @Schema(description = "Token JWT de acceso", example = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...")
        String accessToken,
        @Schema(description = "Tipo de token de autorización", example = "Bearer")
        String tokenType,
        @Schema(description = "Tiempo de expiración del token en segundos", example = "43200")
        long expiresIn,
        @Schema(description = "Datos básicos del usuario autenticado")
        UsuarioResumenResponse usuario) {

    @SuppressWarnings("unchecked")
    public static AuthSesionResponse from(Map<String, Object> payload) {
        Map<String, Object> usuarioMap = (Map<String, Object>) payload.get("usuario");
        Number empresaIdNumber = (Number) usuarioMap.get("empresaId");
        Long empresaId = empresaIdNumber != null ? empresaIdNumber.longValue() : null;
        UsuarioResumenResponse usuario = new UsuarioResumenResponse(
                ((Number) usuarioMap.get("idUsuario")).longValue(),
                ((Number) usuarioMap.get("idPersona")).longValue(),
                (String) usuarioMap.get("nombreCompleto"),
                (String) usuarioMap.get("email"),
                (String) usuarioMap.get("rol"),
                ((Number) usuarioMap.get("activo")).intValue(),
                empresaId);
        return new AuthSesionResponse(
                (String) payload.get("accessToken"),
                (String) payload.get("tokenType"),
                ((Number) payload.get("expiresIn")).longValue(),
                usuario);
    }
}
