package com.belmonte.viajes_service.dto;

public record CalificacionConductorResponse(
        Long conductorId,
        Double promedioCalificacion,
        Long totalEvaluaciones) {
}
