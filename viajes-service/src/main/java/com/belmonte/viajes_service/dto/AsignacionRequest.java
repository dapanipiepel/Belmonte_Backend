package com.belmonte.viajes_service.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record AsignacionRequest(
        @NotNull @Positive Long conductorId,
        @NotNull @Positive Long vehiculoId,
        @Size(max = 500) String motivo) {

    public AsignacionRequest(Long conductorId, Long vehiculoId) {
        this(conductorId, vehiculoId, null);
    }
}
