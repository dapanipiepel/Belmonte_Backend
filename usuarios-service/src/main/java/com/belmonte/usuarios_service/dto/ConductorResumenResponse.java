package com.belmonte.usuarios_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Datos mínimos de un conductor activo para asignar traslados")
public record ConductorResumenResponse(
        @Schema(description = "Identificador del usuario conductor", example = "12")
        Long usuarioId,
        @Schema(description = "Nombre completo del conductor", example = "María Pérez")
        String nombreCompleto) {
}
