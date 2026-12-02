package com.belmonte.usuarios_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Positive;

@Schema(description = "Solicitud para asignar, actualizar o desvincular la empresa de un usuario")
public record UsuarioEmpresaRequest(
        @Schema(description = "ID de la empresa a vincular (enviar null para desvincular)", example = "1", nullable = true)
        @Positive Long empresaId) {}
