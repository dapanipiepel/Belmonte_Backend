package com.belmonte.usuarios_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Solicitud para activar o desactivar un usuario")
public record UsuarioEstadoRequest(
        @Schema(description = "Nuevo estado del usuario (true = activo, false = inactivo)", example = "true")
        @NotNull Boolean activo) {}
