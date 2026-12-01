package com.belmonte.viajes_service.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Schema(description = "Dirección y coordenadas de origen o destino de un traslado. Permite indicar comunaId existente o el nombre de la comuna para resolución/creación automática.")
public record UbicacionRequest(
        @Schema(description = "ID de la comuna (opcional si se envía comuna)", example = "1")
        @Positive Long comunaId,
        @Schema(description = "Nombre de la comuna (get-or-create si no se envía comunaId)", example = "Providencia")
        @JsonAlias({"nombreComuna", "comunaNombre"})
        @Size(max = 100) String comuna,
        @Schema(description = "ID de la región (opcional al crear una comuna por nombre)", example = "1")
        @Positive Long regionId,
        @Schema(description = "Nombre de la región (opcional al crear una comuna por nombre)", example = "Metropolitana")
        @JsonAlias({"nombreRegion"})
        @Size(max = 100) String region,
        @Schema(description = "Nombre del país (opcional al crear una comuna por nombre; por defecto Chile)", example = "Chile")
        @JsonAlias({"nombrePais"})
        @Size(max = 100) String pais,
        @Schema(description = "Dirección completa", example = "Av. Providencia 1234")
        @NotBlank String direccion,
        @Schema(description = "Latitud geográfica", example = "-33.42628")
        @DecimalMin("-90") @DecimalMax("90") BigDecimal latitud,
        @Schema(description = "Longitud geográfica", example = "-70.61099")
        @DecimalMin("-180") @DecimalMax("180") BigDecimal longitud) {

    public UbicacionRequest(Long comunaId, String direccion, BigDecimal latitud, BigDecimal longitud) {
        this(comunaId, null, null, null, null, direccion, latitud, longitud);
    }

    public UbicacionRequest conComunaId(Long comunaIdResuelta) {
        return new UbicacionRequest(comunaIdResuelta, comuna, regionId, region, pais, direccion, latitud, longitud);
    }
}
