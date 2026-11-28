package com.belmonte.viajes_service.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;

public record EditarTrasladoRequest(
        @Valid @NotNull UbicacionRequest origen,
        @Valid @NotNull UbicacionRequest destino,
        @NotNull OffsetDateTime fechaHoraViaje,
        @NotNull OffsetDateTime fechaHoraTerminoEstimado,
        @Size(max = 30) String numeroVuelo,
        @Size(max = 500) String motivo) {}
