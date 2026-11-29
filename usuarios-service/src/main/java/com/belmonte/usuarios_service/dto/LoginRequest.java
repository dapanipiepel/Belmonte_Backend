package com.belmonte.usuarios_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Credenciales de acceso para iniciar sesión")
public record LoginRequest(
        @Schema(description = "Correo electrónico registrado del usuario", example = "admin@belmonte.cl", requiredMode = Schema.RequiredMode.REQUIRED)
        String email,
        @Schema(description = "Contraseña del usuario", example = "Admin1234!", requiredMode = Schema.RequiredMode.REQUIRED)
        String password) {

    @Override
    public String toString() {
        return "LoginRequest[email=" + email + ", password=***]";
    }
}
