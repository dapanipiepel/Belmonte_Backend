package com.belmonte.usuarios_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Respuesta simple con mensaje de confirmación")
public record MensajeResponse(
        @Schema(description = "Mensaje descriptivo del resultado de la operación", example = "Operacion completada")
        String mensaje) {
}
