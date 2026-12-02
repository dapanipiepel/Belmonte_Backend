package com.belmonte.viajes_service.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record EditarTrasladoRequest(
        @Valid @NotNull UbicacionRequest origen,
        @Valid @NotNull UbicacionRequest destino,
        @NotNull OffsetDateTime fechaHoraViaje,
        @NotNull OffsetDateTime fechaHoraTerminoEstimado,
        @Size(max = 30) String numeroVuelo,
        @Size(max = 500) String motivo,
        @DecimalMin("0.00") @Digits(integer = 6, fraction = 2) BigDecimal distanciaKm,
        @Positive @Max(10080) Integer duracionEstimadaMinutos) {

    public EditarTrasladoRequest(
            UbicacionRequest origen,
            UbicacionRequest destino,
            OffsetDateTime fechaHoraViaje,
            OffsetDateTime fechaHoraTerminoEstimado,
            String numeroVuelo,
            String motivo) {
        this(origen, destino, fechaHoraViaje, fechaHoraTerminoEstimado, numeroVuelo, motivo, null, null);
    }
}
