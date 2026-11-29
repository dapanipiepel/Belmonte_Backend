package com.belmonte.usuarios_service.service;

import com.belmonte.usuarios_service.dto.PasajeroRequest;
import com.belmonte.usuarios_service.repository.OperacionPasajeroRepository;
import com.belmonte.usuarios_service.security.IdentidadSesion;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class PasajeroOperacionTransacciones {
    private static final String OPERACION_CREAR = "CREAR";

    private final PasajeroService pasajeros;
    private final OperacionPasajeroRepository operaciones;
    private final JdbcTemplate jdbc;
    private final RelojBaseDatos reloj;
    private final ObjectMapper json;

    public PasajeroOperacionTransacciones(PasajeroService pasajeros, OperacionPasajeroRepository operaciones,
            JdbcTemplate jdbc, RelojBaseDatos reloj, ObjectMapper json) {
        this.pasajeros = pasajeros;
        this.operaciones = operaciones;
        this.jdbc = jdbc;
        this.reloj = reloj;
        this.json = json;
    }

    @Transactional
    public Resultado ejecutarCreacion(String clave, IdentidadSesion actor, PasajeroRequest request,
            String emailNormalizado) {
        OffsetDateTime ahora = pasajeros.bloquearYValidar(actor);
        PasajeroService.SolicitudNormalizada solicitud = pasajeros.normalizarSolicitud(request, emailNormalizado);
        String hash = huella(solicitud);

        var previa = operaciones.findByClave(clave).orElse(null);
        if (previa != null) {
            if (!OPERACION_CREAR.equals(previa.getOperacion())
                    || !Objects.equals(actor.usuarioId(), previa.getActorId())
                    || !Objects.equals(hash, previa.getSolicitudHash())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Clave de idempotencia reutilizada");
            }
            if (!"COMPLETADA".equals(previa.getEstado()) || previa.getExpiraEn() == null
                    || !previa.getExpiraEn().isAfter(ahora)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Clave de idempotencia no disponible");
            }
            return new Resultado(previa.getRespuestaCodigo(), previa.getRespuestaJson());
        }

        Resultado resultado;
        try {
            PasajeroService.Pasajero creado = pasajeros.crearNormalizado(solicitud);
            resultado = new Resultado(HttpStatus.CREATED.value(), json.writeValueAsString(creado));
        } catch (ResponseStatusException exception) {
            int status = exception.getStatusCode().value();
            if ((status != HttpStatus.NOT_FOUND.value() && status != HttpStatus.CONFLICT.value())
                    || exception.getReason() == null) {
                throw exception;
            }
            resultado = new Resultado(status, json.writeValueAsString(Map.of("error", exception.getReason())));
        }

        jdbc.update("""
                INSERT INTO operaciones_pasajero
                (clave, actor_id, operacion, solicitud_hash, estado,
                 respuesta_codigo, respuesta_json, creado_en, expira_en)
                VALUES (?, ?, ?, ?, 'COMPLETADA', ?, ?, ?, ?)
                """, clave, actor.usuarioId(), OPERACION_CREAR, hash,
                resultado.codigo(), resultado.cuerpo(), ahora, ahora.plusDays(30));
        return resultado;
    }

    @Transactional(readOnly = true)
    public Consulta consultar(String clave, IdentidadSesion actor) {
        OffsetDateTime ahora = pasajeros.validarSesionSoloLectura(actor);
        var operacion = operaciones.findByClave(clave).orElse(null);
        if (operacion == null || !Objects.equals(actor.usuarioId(), operacion.getActorId())
                || !"COMPLETADA".equals(operacion.getEstado())
                || operacion.getExpiraEn() == null || !operacion.getExpiraEn().isAfter(ahora)) {
            return new Consulta("NO_DISPONIBLE", null, null);
        }
        return new Consulta("COMPLETADA", operacion.getRespuestaCodigo(),
                json.readTree(operacion.getRespuestaJson()));
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 60000)
    @Transactional
    public void limpiarRespuestasExpiradas() {
        operaciones.expirar(reloj.ahora());
    }

    private String huella(PasajeroService.SolicitudNormalizada solicitud) {
        try {
            var datos = new HuellaDatos(OPERACION_CREAR, solicitud.nombreCompleto(), solicitud.paisDocumentoId(),
                    solicitud.tipoDocumentoId(), solicitud.numeroDocumento(), solicitud.email(),
                    solicitud.telefono(), solicitud.empresaId());
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(json.writeValueAsBytes(datos)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 no disponible", exception);
        }
    }

    public record Resultado(int codigo, String cuerpo) {}
    public record Consulta(String estado, Integer codigo, JsonNode resultado) {}

    private record HuellaDatos(String operacion, String nombreCompleto, long paisDocumentoId, long tipoDocumentoId,
            String numeroDocumento, String email, String telefono, long empresaId) {}
}
