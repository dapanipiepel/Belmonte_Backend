package com.belmonte.viajes_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

@Schema(description = "Dirección y coordenadas de origen o destino de un traslado")
public record UbicacionRequest(
        @Schema(description = "ID de la comuna", example = "1")
        @NotNull @Positive Long comunaId,
        @Schema(description = "Dirección completa", example = "Av. Providencia 1234")
        @NotBlank String direccion,
        @Schema(description = "Latitud geográfica", example = "-33.42628")
        @DecimalMin("-90") @DecimalMax("90") BigDecimal latitud,
        @Schema(description = "Longitud geográfica", example = "-70.61099")
        @DecimalMin("-180") @DecimalMax("180") BigDecimal longitud) {}
