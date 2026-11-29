package com.belmonte.usuarios_service.service;

import com.belmonte.usuarios_service.dto.EmpresaRequest;
import com.belmonte.usuarios_service.model.Empresa;
import com.belmonte.usuarios_service.repository.OperacionEmpresaRepository;
import java.time.OffsetDateTime;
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
public class EmpresaOperacionTransacciones {
    private final EmpresaService empresas;
    private final OperacionEmpresaRepository operaciones;
    private final JdbcTemplate jdbc;
    private final RelojBaseDatos reloj;
    private final ObjectMapper json;

    public EmpresaOperacionTransacciones(EmpresaService empresas, OperacionEmpresaRepository operaciones,
            JdbcTemplate jdbc, RelojBaseDatos reloj, ObjectMapper json) {
        this.empresas = empresas;
        this.operaciones = operaciones;
        this.jdbc = jdbc;
        this.reloj = reloj;
        this.json = json;
    }

    @Transactional
    public Resultado ejecutar(String clave, Long actor, Intencion intencion, String hash) {
        OffsetDateTime ahora = reloj.ahora();
        var previa = operaciones.findByClave(clave).orElse(null);
        if (previa != null) {
            if (!intencion.operacion().equals(previa.getOperacion())
                    || !Objects.equals(actor, previa.getActorId())
                    || !Objects.equals(intencion.empresaId(), previa.getEmpresaId())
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
            resultado = switch (intencion) {
                case Creacion creacion -> {
                    Empresa creada = empresas.crear(creacion.request());
                    yield new Resultado(HttpStatus.CREATED.value(), json.writeValueAsString(Detalle.from(creada)));
                }
                case Edicion edicion -> {
                    Empresa editada = empresas.editar(edicion.empresaId(), edicion.request());
                    yield new Resultado(HttpStatus.OK.value(), json.writeValueAsString(Detalle.from(editada)));
                }
                case CambioEstado cambio -> {
                    Empresa actualizada = empresas.cambiarEstado(cambio.empresaId(), cambio.activa());
                    yield new Resultado(HttpStatus.OK.value(), json.writeValueAsString(Detalle.from(actualizada)));
                }
            };
        } catch (ResponseStatusException exception) {
            if (!exception.getStatusCode().is4xxClientError() || exception.getReason() == null) {
                throw exception;
            }
            resultado = new Resultado(exception.getStatusCode().value(),
                    json.writeValueAsString(Map.of("error", exception.getReason())));
        }

        jdbc.update("""
                INSERT INTO operaciones_empresa
                (clave, actor_id, operacion, empresa_id, solicitud_hash, estado,
                 respuesta_codigo, respuesta_json, creado_en, expira_en)
                VALUES (?, ?, ?, ?, ?, 'COMPLETADA', ?, ?, ?, ?)
                """, clave, actor, intencion.operacion(), intencion.empresaId(), hash,
                resultado.codigo(), resultado.cuerpo(), ahora, ahora.plusDays(30));
        return resultado;
    }

    @Transactional(readOnly = true)
    public Consulta consultar(String clave, Long actor) {
        OffsetDateTime ahora = reloj.ahora();
        var operacion = operaciones.findByClave(clave).orElse(null);
        if (operacion == null || !Objects.equals(actor, operacion.getActorId())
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

    public record Resultado(int codigo, String cuerpo) {}
    public record Consulta(String estado, Integer codigo, JsonNode resultado) {}

    public record Detalle(Long idEmpresa, String rutEmpresa, String razonSocial, String telefono,
            String email, boolean activa) {
        static Detalle from(Empresa empresa) {
            return new Detalle(empresa.getIdEmpresa(), empresa.getRutEmpresa(), empresa.getRazonSocial(),
                    empresa.getTelefono(), empresa.getEmail(), empresa.isActiva());
        }
    }

    public sealed interface Intencion permits Creacion, Edicion, CambioEstado {
        String operacion();
        Long empresaId();
    }

    public record Creacion(EmpresaRequest request) implements Intencion {
        public String operacion() { return "CREAR"; }
        public Long empresaId() { return null; }
    }

    public record Edicion(Long empresaId, EmpresaRequest request) implements Intencion {
        public String operacion() { return "EDITAR"; }
    }

    public record CambioEstado(Long empresaId, boolean activa) implements Intencion {
        public String operacion() { return "ESTADO"; }
    }
}
