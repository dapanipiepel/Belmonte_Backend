package com.belmonte.usuarios_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Credenciales de acceso para iniciar sesión")
public record LoginRequest(
        @Schema(description = "Correo electrónico registrado del usuario", example = "admin@belmonte.cl", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank @Size(max = 120)
        String email,
        @Schema(description = "Contraseña del usuario", example = "Admin1234!", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank @Size(max = 72)
        String password) {

    @Override
    public String toString() {
        return "LoginRequest[***]";
    }
}
