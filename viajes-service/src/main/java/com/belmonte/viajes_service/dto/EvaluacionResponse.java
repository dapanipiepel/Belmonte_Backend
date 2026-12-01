package com.belmonte.viajes_service.dto;

import com.belmonte.viajes_service.model.Evaluacion;
import java.time.OffsetDateTime;

public record EvaluacionResponse(
        Long evaluacionId,
        Long trasladoId,
        Long conductorId,
        Integer calificacion,
        String comentario,
        OffsetDateTime fechaCreacion,
        Double promedioCalificacionConductor,
        Long totalEvaluacionesConductor) {

    public static EvaluacionResponse from(
            Evaluacion evaluacion,
            Double promedioCalificacionConductor,
            Long totalEvaluacionesConductor) {
        return new EvaluacionResponse(
                evaluacion.getId(),
                evaluacion.getTraslado().getId(),
                evaluacion.getTraslado().getConductorId(),
                evaluacion.getCalificacion(),
                evaluacion.getComentario(),
                evaluacion.getFechaCreacion(),
                promedioCalificacionConductor,
                totalEvaluacionesConductor);
    }
}
