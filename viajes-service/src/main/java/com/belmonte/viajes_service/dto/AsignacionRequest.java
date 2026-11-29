package com.belmonte.viajes_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

@Schema(description = "Datos para asignar conductor y vehículo a un traslado")
public record AsignacionRequest(
        @Schema(description = "ID del conductor asignado", example = "3")
        @NotNull @Positive Long conductorId,
        @Schema(description = "ID del vehículo asignado", example = "1")
        @NotNull @Positive Long vehiculoId,
        @Schema(description = "Motivo de asignación o reasignación (opcional)", example = "Asignación inicial")
        @Size(max = 500) String motivo) {

    public AsignacionRequest(Long conductorId, Long vehiculoId) {
        this(conductorId, vehiculoId, null);
    }
}
