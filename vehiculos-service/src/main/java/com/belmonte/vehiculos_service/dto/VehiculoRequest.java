package com.belmonte.vehiculos_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

@Schema(description = "Datos para registrar un vehículo")
public record VehiculoRequest(
        @Schema(description = "ID del tipo de vehículo", example = "1")
        @NotNull @Positive Long tipoId,
        @Schema(description = "ID del modelo de vehículo", example = "1")
        @NotNull @Positive Long modeloId,
        @Schema(description = "Patente única del vehículo", example = "ABCD12")
        @NotBlank @Size(max = 10) String patente,
        @Schema(description = "Año de fabricación", example = "2024")
        @NotNull @Min(1) @Max(9999) Integer anio,
        @Schema(description = "Color del vehículo", example = "Blanco")
        @Size(max = 30) String color,
        @Schema(description = "Capacidad máxima de pasajeros", example = "4")
        @NotNull @Min(1) @Max(999) Integer capacidadPasajeros,
        @Schema(description = "Indica si el vehículo inicia activo", example = "true")
        Boolean activo) {}
