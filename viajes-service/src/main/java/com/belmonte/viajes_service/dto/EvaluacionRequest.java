package com.belmonte.viajes_service.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record EvaluacionRequest(
        @NotNull @Min(1) @Max(5) Integer calificacion,
        @Size(max = 255) String comentario) {
}
