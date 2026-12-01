package com.belmonte.viajes_service.service;

import com.belmonte.viajes_service.dto.CalificacionConductorResponse;
import com.belmonte.viajes_service.dto.EvaluacionRequest;
import com.belmonte.viajes_service.dto.EvaluacionResponse;
import com.belmonte.viajes_service.model.Evaluacion;
import com.belmonte.viajes_service.model.Traslado;
import com.belmonte.viajes_service.repository.EvaluacionRepository;
import com.belmonte.viajes_service.repository.TrasladoRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EvaluacionService {

    private final TrasladoRepository trasladoRepository;
    private final TrasladoService trasladoService;
    private final EvaluacionRepository evaluacionRepository;

    public EvaluacionService(
            TrasladoRepository trasladoRepository,
            TrasladoService trasladoService,
            EvaluacionRepository evaluacionRepository) {
        this.trasladoRepository = trasladoRepository;
        this.trasladoService = trasladoService;
        this.evaluacionRepository = evaluacionRepository;
    }

    @Transactional
    public EvaluacionResponse evaluar(
            Long trasladoId, EvaluacionRequest request, Long usuarioId, boolean esAdministrador) {
        Traslado traslado = trasladoRepository.findByIdForUpdate(trasladoId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Traslado no encontrado"));

        if (!esAdministrador && !traslado.getSolicitanteId().equals(usuarioId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Sin permiso para evaluar este traslado");
        }

        String estadoActual = trasladoService.estadoActual(traslado);
        if (!"FINALIZADO".equals(estadoActual)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Solo se pueden evaluar traslados en estado FINALIZADO");
        }

        if (evaluacionRepository.existsByTraslado_Id(trasladoId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Este servicio ya ha sido evaluado");
        }

        String comentario = normalizarComentario(request.comentario());
        OffsetDateTime ahora = OffsetDateTime.now(ZoneOffset.UTC);
        Evaluacion evaluacion = evaluacionRepository.saveAndFlush(new Evaluacion(
                traslado, request.calificacion(), comentario, ahora));

        ResumenCalificacionConductor resumen = obtenerResumenConductor(traslado.getConductorId());
        return EvaluacionResponse.from(evaluacion, resumen.promedio(), resumen.total());
    }

    @Transactional(readOnly = true)
    public ResumenCalificacionConductor obtenerResumenConductor(Long conductorId) {
        if (conductorId == null) {
            return new ResumenCalificacionConductor(null, null);
        }
        long total = evaluacionRepository.contarEvaluacionesPorConductor(conductorId);
        if (total <= 0) {
            return new ResumenCalificacionConductor(null, 0L);
        }
        Double promedio = evaluacionRepository.promedioCalificacionPorConductor(conductorId);
        Double redondeado = promedio == null
                ? null
                : BigDecimal.valueOf(promedio).setScale(2, RoundingMode.HALF_UP).doubleValue();
        return new ResumenCalificacionConductor(redondeado, total);
    }

    @Transactional(readOnly = true)
    public CalificacionConductorResponse consultarCalificacionConductor(Long conductorId) {
        if (conductorId == null || conductorId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "conductorId invalido");
        }
        ResumenCalificacionConductor resumen = obtenerResumenConductor(conductorId);
        return new CalificacionConductorResponse(
                conductorId,
                resumen.promedio(),
                resumen.total() == null ? 0L : resumen.total());
    }

    private String normalizarComentario(String comentario) {
        if (comentario == null || comentario.isBlank()) {
            return null;
        }
        return comentario.trim();
    }

    public record ResumenCalificacionConductor(Double promedio, Long total) {}
}
