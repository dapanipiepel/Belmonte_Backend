package com.belmonte.usuarios_service.controller;

import com.belmonte.usuarios_service.security.InternalApiAuthentication;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InternalPagadorController {
    private final InternalApiAuthentication authentication;
    private final JdbcTemplate jdbc;

    public InternalPagadorController(InternalApiAuthentication authentication, JdbcTemplate jdbc) {
        this.authentication = authentication;
        this.jdbc = jdbc;
    }

    @PostMapping("/internal/pagos/autorizar-empresa")
    public ResponseEntity<AutorizacionEmpresaResponse> autorizarEmpresa(
            @Valid @RequestBody AutorizacionEmpresaRequest request,
            @RequestHeader(value = "X-Belmonte-Internal-Secret", required = false) String secret) {
        authentication.requireValidSecret(secret);

        List<UsuarioEmpresaRow> usuarios = jdbc.query(
                """
                SELECT u.id_usuario, u.persona_id, u.activo, r.nombre_rol, u.empresa_id
                FROM usuarios u
                JOIN roles r ON r.id_rol = u.rol_id
                WHERE u.id_usuario = ?
                """,
                (rs, rowNum) -> new UsuarioEmpresaRow(
                        rs.getLong("id_usuario"),
                        rs.getLong("persona_id"),
                        rs.getInt("activo") == 1,
                        rs.getString("nombre_rol"),
                        rs.getObject("empresa_id", Long.class)),
                request.usuarioId());

        if (usuarios.isEmpty()) {
            return responder(false, null, "Usuario pagador no encontrado");
        }
        UsuarioEmpresaRow usuario = usuarios.get(0);
        if (!usuario.activo() || !"ADMINISTRADOR".equals(usuario.rol())) {
            return responder(false, null, "Solo un administrador activo de empresa puede procesar pagos");
        }

        Long empresaAdminId = usuario.empresaId();
        if (empresaAdminId == null) {
            List<Long> empresaPersona = jdbc.queryForList(
                    "SELECT empresa_id FROM pasajeros WHERE persona_id = ?",
                    Long.class, usuario.personaId());
            if (!empresaPersona.isEmpty()) {
                empresaAdminId = empresaPersona.get(0);
            }
        }
        if (empresaAdminId == null) {
            return responder(false, null, "El administrador no esta vinculado a una empresa");
        }

        List<Integer> activas = jdbc.queryForList(
                "SELECT activa FROM empresas WHERE id_empresa = ?",
                Integer.class, empresaAdminId);
        if (activas.isEmpty() || !Integer.valueOf(1).equals(activas.get(0))) {
            return responder(false, empresaAdminId, "La empresa vinculada al administrador esta inactiva");
        }

        String placeholders = String.join(",", Collections.nCopies(request.pasajeroIds().size(), "?"));
        List<PasajeroEmpresaRow> pasajeros = jdbc.query(
                "SELECT id_pasajero, empresa_id FROM pasajeros WHERE id_pasajero IN (" + placeholders + ")",
                (rs, rowNum) -> new PasajeroEmpresaRow(
                        rs.getLong("id_pasajero"),
                        rs.getLong("empresa_id")),
                request.pasajeroIds().toArray());

        if (pasajeros.size() != request.pasajeroIds().size()) {
            return responder(false, empresaAdminId, "No fue posible verificar la empresa de todos los pasajeros");
        }

        final Long empresaEsperada = empresaAdminId;
        boolean todosPertenecen = pasajeros.stream()
                .allMatch(p -> empresaEsperada.equals(p.empresaId()));
        if (!todosPertenecen) {
            return responder(false, empresaAdminId, "El traslado no corresponde a la empresa del administrador");
        }

        return responder(true, empresaAdminId, "OK");
    }

    private ResponseEntity<AutorizacionEmpresaResponse> responder(
            boolean autorizado, Long empresaId, String motivo) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new AutorizacionEmpresaResponse(autorizado, empresaId, motivo));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<Map<String, String>> solicitudInvalida() {
        return ResponseEntity.badRequest()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Solicitud de autorizacion de pago invalida"));
    }

    private record UsuarioEmpresaRow(Long usuarioId, Long personaId, boolean activo, String rol, Long empresaId) {}
    private record PasajeroEmpresaRow(Long pasajeroId, Long empresaId) {}

    public record AutorizacionEmpresaRequest(
            @NotNull @Positive Long usuarioId,
            @NotEmpty @Size(max = 50) Set<@NotNull @Positive Long> pasajeroIds) {}

    public record AutorizacionEmpresaResponse(
            boolean autorizado,
            Long empresaId,
            String motivo) {}
}
