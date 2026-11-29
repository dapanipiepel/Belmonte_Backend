package com.belmonte.viajes_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.OffsetDateTime;
import java.util.Set;

@Schema(description = "Datos para solicitar la creación de un traslado")
public record TrasladoRequest(
        @Schema(description = "Ubicación de origen del traslado")
        @Valid @NotNull UbicacionRequest origen,
        @Schema(description = "Ubicación de destino del traslado")
        @Valid @NotNull UbicacionRequest destino,
        @Schema(description = "Fecha y hora programada de inicio (ISO-8601 con zona horaria)", example = "2026-12-01T09:00:00-03:00")
        @NotNull OffsetDateTime fechaHoraViaje,
        @Schema(description = "Fecha y hora estimada de término (ISO-8601 con zona horaria)", example = "2026-12-01T10:00:00-03:00")
        @NotNull OffsetDateTime fechaHoraTerminoEstimado,
        @Schema(description = "Número de vuelo asociado (opcional)", example = "LA123")
        String numeroVuelo,
        @Schema(description = "Conjunto de IDs de pasajeros que viajan", example = "[1, 2]")
        @NotEmpty Set<@NotNull @Positive Long> pasajeroIds) {}
