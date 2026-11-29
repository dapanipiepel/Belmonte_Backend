package com.belmonte.usuarios_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

@Schema(description = "Solicitud para cambiar el rol de un usuario")
public record UsuarioRolRequest(
        @Schema(description = "ID del nuevo rol a asignar", example = "2")
        @NotNull @Positive Long rolId) {}
