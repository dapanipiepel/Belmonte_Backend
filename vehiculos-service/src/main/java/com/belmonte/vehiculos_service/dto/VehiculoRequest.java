package com.belmonte.vehiculos_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

@Schema(description = "Datos para registrar un vehículo. Permite referenciar catálogos existentes por ID o enviar tipo, marca y modelo como texto para resolución/creación automática.")
public record VehiculoRequest(
        @Schema(description = "ID del tipo de vehículo (opcional si se envía tipo)", example = "1")
        @Positive Long tipoId,
        @Schema(description = "Nombre o descripción del tipo de vehículo (get-or-create si no se envía tipoId)", example = "Van")
        @Size(max = 100) String tipo,
        @Schema(description = "Código opcional del tipo de vehículo cuando se crea por texto", example = "VAN")
        @Size(max = 20) String tipoCodigo,
        @Schema(description = "ID de la marca del vehículo (opcional si se envía marca o modeloId)", example = "1")
        @Positive Long marcaId,
        @Schema(description = "Nombre de la marca del vehículo (get-or-create junto con modelo si no se envía modeloId)", example = "Toyota")
        @Size(max = 50) String marca,
        @Schema(description = "ID del modelo de vehículo (opcional si se envía modelo junto con marca o marcaId)", example = "1")
        @Positive Long modeloId,
        @Schema(description = "Nombre del modelo de vehículo (get-or-create si no se envía modeloId)", example = "Hiace")
        @Size(max = 50) String modelo,
        @Schema(description = "Patente única del vehículo", example = "ABCD12")
        @NotBlank @Size(max = 10) String patente,
        @Schema(description = "Año de fabricación", example = "2024")
        @NotNull @Min(1) @Max(9999) Integer anio,
        @Schema(description = "Color del vehículo", example = "Blanco")
        @Size(max = 30) String color,
        @Schema(description = "Capacidad máxima de pasajeros", example = "4")
        @NotNull @Min(1) @Max(999) Integer capacidadPasajeros,
        @Schema(description = "Indica si el vehículo inicia activo", example = "true")
        Boolean activo) {

    public VehiculoRequest(Long tipoId, Long modeloId, String patente, Integer anio,
                           String color, Integer capacidadPasajeros, Boolean activo) {
        this(tipoId, null, null, null, null, modeloId, null, patente, anio, color, capacidadPasajeros, activo);
    }
}
