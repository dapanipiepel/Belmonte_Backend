package com.belmonte.usuarios_service.service;

import com.belmonte.usuarios_service.dto.BusquedaPasajeroRequest;
import com.belmonte.usuarios_service.dto.PasajeroRequest;
import com.belmonte.usuarios_service.security.IdentidadSesion;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PasajeroService {
    private final JdbcTemplate jdbc;
    private final RelojBaseDatos reloj;

    public PasajeroService(JdbcTemplate jdbc, RelojBaseDatos reloj) {
        this.jdbc = jdbc;
        this.reloj = reloj;
    }

    @Transactional
    public Pasajero crear(IdentidadSesion actor, PasajeroRequest request) {
        bloquearYValidar(actor);
        String email = normalizarCorreo(request.email());
        SolicitudNormalizada solicitud = normalizarSolicitud(request, email);
        return crearInterno(solicitud);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    Pasajero crearNormalizado(SolicitudNormalizada solicitud) {
        return crearInterno(solicitud);
    }

    SolicitudNormalizada normalizarSolicitud(PasajeroRequest request, String emailNormalizado) {
        String nombre = request.nombreCompleto().trim();
        String telefono = request.telefono().trim();
        if (nombre.isEmpty() || telefono.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Datos de pasajero invalidos");
        }
        List<String> tipos = jdbc.queryForList(
                "SELECT codigo_tipo FROM tipos_documento WHERE id_tipo_documento = ?",
                String.class, request.tipoDocumentoId());
        String codigoTipo = tipos.isEmpty() ? null : tipos.get(0);
        String documento;
        try {
            documento = codigoTipo != null
                    ? NormalizadorPasajero.normalizarDocumento(codigoTipo, request.numeroDocumento())
                    : NormalizadorPasajero.normalizarDocumentoGenerico(request.numeroDocumento());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Numero de documento invalido");
        }
        return new SolicitudNormalizada(nombre, request.paisDocumentoId(), request.tipoDocumentoId(),
                codigoTipo, documento, emailNormalizado, telefono, request.empresaId());
    }

    String normalizarCorreo(String email) {
        try {
            return NormalizadorPasajero.normalizarCorreo(email);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Correo electronico invalido");
        }
    }

    private Pasajero crearInterno(SolicitudNormalizada solicitud) {
        if (solicitud.codigoTipo() == null || !existe("paises", "id_pais", solicitud.paisDocumentoId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Referencia de pasajero no encontrada");
        }
        List<Integer> estadoEmpresa = jdbc.queryForList(
                "SELECT activa FROM empresas WHERE id_empresa = ?", Integer.class, solicitud.empresaId());
        if (estadoEmpresa.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Referencia de pasajero no encontrada");
        }
        if (!Integer.valueOf(1).equals(estadoEmpresa.get(0))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Empresa inactiva");
        }
        try {
            List<PersonaExistente> personas = buscarPersonasCoincidentes(solicitud);
            long personaId;
            if (personas.isEmpty()) {
                var clave = new GeneratedKeyHolder();
                jdbc.update(connection -> {
                    var statement = connection.prepareStatement("""
                            INSERT INTO personas
                            (pais_documento_id, tipo_documento_id, rut_dni, nombre_completo, email, telefono, fecha_creacion)
                            VALUES (?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                            """, new String[]{"ID_PERSONA"});
                    statement.setLong(1, solicitud.paisDocumentoId());
                    statement.setLong(2, solicitud.tipoDocumentoId());
                    statement.setString(3, solicitud.numeroDocumento());
                    statement.setString(4, solicitud.nombreCompleto());
                    statement.setString(5, solicitud.email());
                    statement.setString(6, solicitud.telefono());
                    return statement;
                }, clave);
                personaId = claveGenerada(clave);
            } else {
                if (personas.size() != 1) {
                    throw conflicto();
                }
                PersonaExistente persona = personas.get(0);
                if (persona.pais() != solicitud.paisDocumentoId()
                        || persona.tipo() != solicitud.tipoDocumentoId()
                        || !NormalizadorPasajero.equivalenDocumentos(
                                solicitud.codigoTipo(), persona.documento(), solicitud.numeroDocumento())
                        || !persona.nombre().equals(solicitud.nombreCompleto())
                        || !NormalizadorPasajero.equivalenCorreos(persona.email(), solicitud.email())
                        || !Objects.equals(persona.telefono(), solicitud.telefono())) {
                    throw conflicto();
                }
                personaId = persona.id();
            }
            var clave = new GeneratedKeyHolder();
            jdbc.update(connection -> {
                var statement = connection.prepareStatement(
                        "INSERT INTO pasajeros (persona_id, empresa_id) VALUES (?, ?)", new String[]{"ID_PASAJERO"});
                statement.setLong(1, personaId);
                statement.setLong(2, solicitud.empresaId());
                return statement;
            }, clave);
            long id = claveGenerada(clave);
            return consultarId(id);
        } catch (DataIntegrityViolationException | UncategorizedSQLException exception) {
            if (esErrorSql(exception, 1, "23505")) {
                throw conflicto();
            }
            if (esErrorSql(exception, 12899, "22001")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Campo de pasajero demasiado largo para la base de datos");
            }
            throw exception;
        }
    }

    private List<PersonaExistente> buscarPersonasCoincidentes(SolicitudNormalizada solicitud) {
        if (NormalizadorPasajero.esTipoRutChileno(solicitud.codigoTipo())) {
            String rutCompacto = NormalizadorPasajero.claveCompactaRut(solicitud.numeroDocumento());
            return jdbc.query("""
                    SELECT id_persona, pais_documento_id, tipo_documento_id, rut_dni, nombre_completo, email, telefono
                    FROM personas
                    WHERE (pais_documento_id = ? AND tipo_documento_id = ?
                           AND (rut_dni = ?
                                OR LTRIM(UPPER(REPLACE(REPLACE(REPLACE(rut_dni, '.', ''), ' ', ''), '-', '')), '0') = ?))
                       OR LOWER(TRIM(email)) = ?
                    """, (rs, row) -> mapearPersona(rs),
                    solicitud.paisDocumentoId(), solicitud.tipoDocumentoId(),
                    solicitud.numeroDocumento(), rutCompacto, solicitud.email());
        }
        return jdbc.query("""
                SELECT id_persona, pais_documento_id, tipo_documento_id, rut_dni, nombre_completo, email, telefono
                FROM personas
                WHERE (pais_documento_id = ? AND tipo_documento_id = ?
                       AND (rut_dni = ?
                            OR UPPER(REPLACE(REPLACE(TRIM(rut_dni), '.', ''), ' ', '')) = ?))
                   OR LOWER(TRIM(email)) = ?
                """, (rs, row) -> mapearPersona(rs),
                solicitud.paisDocumentoId(), solicitud.tipoDocumentoId(),
                solicitud.numeroDocumento(), solicitud.numeroDocumento(), solicitud.email());
    }

    private PersonaExistente mapearPersona(ResultSet rs) throws SQLException {
        return new PersonaExistente(rs.getLong("id_persona"), rs.getLong("pais_documento_id"),
                rs.getLong("tipo_documento_id"), rs.getString("rut_dni"), rs.getString("nombre_completo"),
                rs.getString("email"), rs.getString("telefono"));
    }

    @Transactional
    public Busqueda buscar(IdentidadSesion identidad, BusquedaPasajeroRequest request) {
        OffsetDateTime ahora = bloquearYValidar(identidad);
        Long actor = identidad.usuarioId();
        Integer consultadas = jdbc.queryForObject("""
                SELECT COUNT(*) FROM auditoria_busqueda_pasajeros
                WHERE actor_id = ? AND fecha_evento > ? AND resultado <> 'LIMITADA'
                """, Integer.class, actor, ahora.minusMinutes(1));
        if (consultadas == null) {
            throw new IllegalStateException("No se pudo contar las busquedas");
        }
        if (consultadas >= 30) {
            auditar(actor, ahora, "LIMITADA", 0);
            return new Busqueda(true, List.of(), request.pagina(), false);
        }
        String textoRaw = request.texto().trim();
        String texto = patronLike(textoRaw);
        String docLimpio = request.campo() == BusquedaPasajeroRequest.Campo.DOCUMENTO
                ? NormalizadorPasajero.limpiarDocumentoParaBusqueda(textoRaw)
                : "";
        boolean busquedaDocumentoDual = request.campo() == BusquedaPasajeroRequest.Campo.DOCUMENTO
                && !docLimpio.isEmpty() && !docLimpio.equalsIgnoreCase(textoRaw);
        String campo = switch (request.campo()) {
            case NOMBRE -> "LOWER(p.nombre_completo) LIKE LOWER(?) ESCAPE '!'";
            case DOCUMENTO -> busquedaDocumentoDual
                    ? "(LOWER(p.rut_dni) LIKE LOWER(?) ESCAPE '!' OR LOWER(REPLACE(REPLACE(p.rut_dni, '.', ''), ' ', '')) LIKE LOWER(?) ESCAPE '!')"
                    : "LOWER(p.rut_dni) LIKE LOWER(?) ESCAPE '!'";
            case CORREO -> "LOWER(p.email) LIKE LOWER(?) ESCAPE '!'";
            case EMPRESA -> "(LOWER(e.razon_social) LIKE LOWER(?) ESCAPE '!' OR LOWER(e.rut_empresa) LIKE LOWER(?) ESCAPE '!')";
        };
        long offset = (long) request.pagina() * request.tamano();
        String sql = CONSULTA + " WHERE " + campo
                + " ORDER BY p.nombre_completo, pa.id_pasajero OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
        Object[] parametros;
        if (request.campo() == BusquedaPasajeroRequest.Campo.EMPRESA) {
            parametros = new Object[]{texto, texto, offset, request.tamano() + 1};
        } else if (busquedaDocumentoDual) {
            parametros = new Object[]{texto, patronLike(docLimpio), offset, request.tamano() + 1};
        } else {
            parametros = new Object[]{texto, offset, request.tamano() + 1};
        }
        List<Pasajero> encontrados = jdbc.query(sql, (rs, row) -> mapear(rs), parametros);
        boolean hayMas = encontrados.size() > request.tamano();
        List<Pasajero> pagina = hayMas ? List.copyOf(encontrados.subList(0, request.tamano())) : encontrados;
        auditar(actor, ahora, pagina.isEmpty() ? "SIN_RESULTADOS" : "RESULTADOS", pagina.size());
        return new Busqueda(false, pagina, request.pagina(), hayMas);
    }

    private static final String CONSULTA = """
            SELECT pa.id_pasajero, p.nombre_completo, p.pais_documento_id, p.tipo_documento_id,
                   p.rut_dni, p.email, p.telefono, e.id_empresa, e.razon_social
            FROM pasajeros pa JOIN personas p ON p.id_persona = pa.persona_id
            JOIN empresas e ON e.id_empresa = pa.empresa_id
            """;

    private Pasajero consultarId(long id) {
        return jdbc.query(CONSULTA + " WHERE pa.id_pasajero = ?", (rs, row) -> mapear(rs), id)
                .stream().findFirst().orElseThrow(() -> new IllegalStateException("No se encontro el pasajero creado"));
    }

    private Pasajero mapear(ResultSet rs) throws SQLException {
        return new Pasajero(rs.getLong("id_pasajero"), rs.getString("nombre_completo"),
                rs.getLong("pais_documento_id"), rs.getLong("tipo_documento_id"), rs.getString("rut_dni"),
                rs.getString("email"), rs.getString("telefono"), rs.getLong("id_empresa"), rs.getString("razon_social"));
    }

    private String patronLike(String valor) {
        return "%" + valor.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }

    private void auditar(Long actor, OffsetDateTime fecha, String resultado, int cantidad) {
        jdbc.update("INSERT INTO auditoria_busqueda_pasajeros (actor_id, fecha_evento, resultado, cantidad) VALUES (?, ?, ?, ?)",
                actor, fecha, resultado, cantidad);
    }

    OffsetDateTime bloquearYValidar(IdentidadSesion identidad) {
        validarIdentidadBasica(identidad);
        List<Long> bloqueados = jdbc.queryForList(
                "SELECT id_usuario FROM usuarios WHERE id_usuario = ? FOR UPDATE", Long.class, identidad.usuarioId());
        if (bloqueados.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion invalida");
        }
        return validarSesionActual(identidad);
    }

    OffsetDateTime validarSesionSoloLectura(IdentidadSesion identidad) {
        validarIdentidadBasica(identidad);
        return validarSesionActual(identidad);
    }

    void validarIdentidadBasica(IdentidadSesion identidad) {
        if (identidad == null || identidad.usuarioId() == null || identidad.usuarioId() <= 0
                || identidad.sesionId() == null || identidad.sesionId().isBlank()
                || identidad.jwtExpiraEn() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion invalida");
        }
    }

    private OffsetDateTime validarSesionActual(IdentidadSesion identidad) {
        OffsetDateTime ahora = reloj.ahora();
        Integer validas = jdbc.queryForObject("""
                SELECT COUNT(*) FROM sesiones_usuario s
                JOIN usuarios u ON u.id_usuario = s.usuario_id
                JOIN roles r ON r.id_rol = u.rol_id
                WHERE s.sesion_id = ? AND s.usuario_id = ? AND s.activa = 1
                  AND s.fecha_expiracion_instante > ? AND u.activo = 1
                  AND r.nombre_rol IN ('ADMINISTRADOR', 'SOLICITANTE')
                """, Integer.class, identidad.sesionId(), identidad.usuarioId(), ahora);
        if (!identidad.jwtExpiraEn().isAfter(ahora) || validas == null || validas != 1) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion invalida");
        }
        return ahora;
    }

    private boolean existe(String tabla, String columna, Long id) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + tabla + " WHERE " + columna + " = ?",
                Integer.class, id);
        return count != null && count == 1;
    }

    private long claveGenerada(GeneratedKeyHolder holder) {
        Number id = holder.getKey();
        if (id == null) {
            throw new IllegalStateException("No se obtuvo el identificador generado");
        }
        return id.longValue();
    }

    private boolean esErrorSql(Throwable error, int codigo, String estado) {
        for (Throwable causa = error; causa != null; causa = causa.getCause()) {
            if (causa instanceof SQLException sql
                    && (sql.getErrorCode() == codigo || estado.equals(sql.getSQLState()))) {
                return true;
            }
        }
        return false;
    }

    private ResponseStatusException conflicto() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Persona o pasajero ya registrado o con datos diferentes");
    }

    record SolicitudNormalizada(String nombreCompleto, long paisDocumentoId, long tipoDocumentoId,
                                String codigoTipo, String numeroDocumento, String email,
                                String telefono, long empresaId) {}

    private record PersonaExistente(long id, long pais, long tipo, String documento, String nombre,
                                   String email, String telefono) {}
    public record Pasajero(long idPasajero, String nombreCompleto, long paisDocumentoId, long tipoDocumentoId,
                           String numeroDocumento, String email, String telefono, long empresaId, String empresa) {}
    public record Busqueda(boolean limitada, List<Pasajero> pasajeros, int pagina, boolean hayMas) {}
}
