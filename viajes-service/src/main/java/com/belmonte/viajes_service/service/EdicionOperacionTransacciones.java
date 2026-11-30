package com.belmonte.viajes_service.service;

import com.belmonte.viajes_service.dto.EditarTrasladoRequest;
import com.belmonte.viajes_service.dto.TrasladoResponse;
import com.belmonte.viajes_service.model.OperacionTraslado;
import com.belmonte.viajes_service.repository.OperacionTrasladoRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class EdicionOperacionTransacciones {
    private final OperacionTrasladoRepository operaciones;
    private final TrasladoService traslados;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final EntityManager entityManager;

    public EdicionOperacionTransacciones(
            OperacionTrasladoRepository operaciones,
            TrasladoService traslados,
            JdbcTemplate jdbc,
            ObjectMapper json,
            EntityManager entityManager) {
        this.operaciones = operaciones;
        this.traslados = traslados;
        this.jdbc = jdbc;
        this.json = json;
        this.entityManager = entityManager;
    }

    @Transactional
    public void reservar(String clave, Long actorId, String sesionId,
                         Long trasladoId, String hash,
                         EditarTrasladoRequest request,
                         OffsetDateTime jwtExpiraEn) {
        jdbc.update("""
                INSERT INTO operaciones_traslados
                (clave, actor_id, operacion, traslado_id, respuesta_codigo,
                 creado_en, estado_operacion, solicitud_hash,
                 sesion_original, jwt_original_expira_en)
                VALUES (?, ?, 'edicion', ?, 102, ?, 'PENDIENTE', ?, ?, ?)
                """, clave, actorId, trasladoId, ahora(), hash,
                sesionId, jwtExpiraEn);
    }

    @Transactional
    public Preparacion preparar(String clave, Long actorId, Long trasladoId,
                                EditarTrasladoRequest request, String hash) {
        OperacionTraslado operacion = cargar(clave);
        Resultado anterior = verificarAnterior(
                operacion, actorId, trasladoId, hash);
        if (anterior != null) {
            return new Preparacion(anterior, null, null);
        }
        var traslado = traslados.buscar(trasladoId).orElse(null);
        if (traslado == null) {
            return new Preparacion(
                    completar(operacion, clave, actorId, trasladoId,
                            request, hash,
                            error(404, "Traslado no encontrado")),
                    null, null);
        }
        return new Preparacion(
                null,
                traslado.getOrigen().getComunaId(),
                traslado.getDestino().getComunaId());
    }

    @Transactional
    public Resultado rechazar(String clave, Long actorId, Long trasladoId,
                              EditarTrasladoRequest request, String hash,
                              int codigo, String motivo) {
        OperacionTraslado operacion = cargar(clave);
        Resultado anterior = verificarAnterior(
                operacion, actorId, trasladoId, hash);
        if (anterior != null) {
            return anterior;
        }
        return completar(operacion, clave, actorId, trasladoId,
                request, hash, error(codigo,
                        motivo == null ? "Comuna no encontrada" : motivo));
    }

    @Transactional
    public Resultado procesar(String clave, Long actorId, Long trasladoId,
                              EditarTrasladoRequest request, String hash) {
        OperacionTraslado operacion = cargar(clave);
        Resultado anterior = verificarAnterior(
                operacion, actorId, trasladoId, hash);
        if (anterior != null) {
            return anterior;
        }

        Resultado resultado;
        try {
            traslados.bloquearOperaciones();
            var traslado = traslados.editar(trasladoId, request, actorId);
            resultado = new Resultado(
                    200,
                    json.writeValueAsString(
                            TrasladoResponse.from(
                                    traslado,
                                    traslados.estadoActual(traslado))));
        } catch (ResponseStatusException exception) {
            if (!exception.getStatusCode().is4xxClientError()) {
                throw exception;
            }
            resultado = error(
                    exception.getStatusCode().value(),
                    exception.getReason());
        }
        return completar(operacion, clave, actorId, trasladoId,
                request, hash, resultado);
    }

    private Resultado completar(OperacionTraslado operacion, String clave,
                                Long actorId, Long trasladoId,
                                EditarTrasladoRequest request, String hash,
                                Resultado resultado) {
        operacion.completar(
                resultado.codigo(), resultado.cuerpo(), ahora().plusDays(30));
        return resultado;
    }

    private Resultado verificarAnterior(OperacionTraslado operacion,
                                        Long actorId, Long trasladoId,
                                        String hash) {
        if ("EXPIRADA".equals(operacion.getEstadoOperacion())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Clave de idempotencia expirada");
        }
        if (!"edicion".equals(operacion.getOperacion())
                || !Objects.equals(actorId, operacion.getActorId())
                || !Objects.equals(trasladoId, operacion.getTrasladoId())
                || !Objects.equals(hash, operacion.getSolicitudHash())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Clave de idempotencia reutilizada");
        }
        if ("COMPLETADA".equals(operacion.getEstadoOperacion())) {
            if (operacion.getExpiraEn() == null
                    || !operacion.getExpiraEn().isAfter(ahora())) {
                operacion.expirar();
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Clave de idempotencia expirada");
            }
            return new Resultado(
                    operacion.getRespuestaCodigo(),
                    operacion.getRespuestaJson());
        }
        if (!"PENDIENTE".equals(operacion.getEstadoOperacion())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Clave de idempotencia anterior no verificable");
        }
        return null;
    }

    private OperacionTraslado cargar(String clave) {
        OperacionTraslado operacion = operaciones.findForUpdate(clave)
                .orElseThrow(() -> new IllegalStateException(
                        "No se encontro la reserva de edicion"));
        entityManager.refresh(operacion, LockModeType.PESSIMISTIC_WRITE);
        return operacion;
    }

    @Transactional(readOnly = true)
    public Consulta consultar(String clave, Long actorId) {
        OperacionTraslado operacion =
                operaciones.findByClave(clave).orElse(null);
        if (operacion == null
                || !"edicion".equals(operacion.getOperacion())
                || !Objects.equals(actorId, operacion.getActorId())
                || "EXPIRADA".equals(operacion.getEstadoOperacion())) {
            return new Consulta("NO_DISPONIBLE", null, null);
        }
        if ("PENDIENTE".equals(operacion.getEstadoOperacion())) {
            return new Consulta("PENDIENTE", null, null);
        }
        if (!"COMPLETADA".equals(operacion.getEstadoOperacion())
                || operacion.getExpiraEn() == null
                || !operacion.getExpiraEn().isAfter(ahora())) {
            return new Consulta("NO_DISPONIBLE", null, null);
        }
        return new Consulta(
                "COMPLETADA",
                operacion.getRespuestaCodigo(),
                json.readTree(operacion.getRespuestaJson()));
    }

    private Resultado error(int codigo, String motivo) {
        return new Resultado(
                codigo,
                json.writeValueAsString(
                        Map.of("error",
                                motivo == null ? "Solicitud invalida" : motivo)));
    }

    private OffsetDateTime ahora() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }

    public record Resultado(int codigo, String cuerpo) {}
    public record Preparacion(Resultado resultado,
                              Long origenAnterior,
                              Long destinoAnterior) {}
    public record Consulta(String estado, Integer codigo, JsonNode resultado) {}
}
