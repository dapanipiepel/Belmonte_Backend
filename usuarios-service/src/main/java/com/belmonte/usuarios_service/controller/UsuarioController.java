
package com.belmonte.usuarios_service.controller;

import com.belmonte.usuarios_service.model.Usuario;
import com.belmonte.usuarios_service.service.UsuarioService;
import com.belmonte.usuarios_service.service.CambioUsuarioIdempotenteService;
import com.belmonte.usuarios_service.service.CambioUsuarioTransacciones;
import com.belmonte.usuarios_service.security.IdentidadSesion;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import java.util.List;

import com.belmonte.usuarios_service.dto.UsuarioEmpresaRequest;
import com.belmonte.usuarios_service.dto.UsuarioEstadoRequest;
import com.belmonte.usuarios_service.dto.UsuarioResumenResponse;
import com.belmonte.usuarios_service.dto.UsuarioRolRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

@RestController
@RequestMapping("/api/usuarios")
public class UsuarioController {

    private final UsuarioService usuarioService;
    private final CambioUsuarioIdempotenteService cambios;

    public UsuarioController(UsuarioService usuarioService, CambioUsuarioIdempotenteService cambios) {
        this.usuarioService = usuarioService;
        this.cambios = cambios;
    }

    @PostMapping
    public ResponseEntity<UsuarioRegistradoResponse> registrarUsuario(
            @RequestBody Usuario usuario) {

        Usuario usuarioGuardado =
                usuarioService.registrarUsuario(usuario);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new UsuarioRegistradoResponse(
                        "Usuario registrado correctamente",
                        usuarioGuardado.getIdUsuario(),
                        usuarioGuardado.getPersona().getIdPersona(),
                        usuarioGuardado.getRol().getNombreRol(),
                        usuarioGuardado.getActivo(),
                        usuarioGuardado.getEmpresa() != null ? usuarioGuardado.getEmpresa().getIdEmpresa() : null
                ));
    }

    @GetMapping
    public ResponseEntity<List<UsuarioResumenResponse>> listarUsuarios() {
        List<UsuarioResumenResponse> usuarios = usuarioService.listarUsuarios()
                .stream()
                .map(UsuarioResumenResponse::from)
                .toList();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(usuarios);
    }

    @PostMapping("/{id}/revocar-sesiones")
    public ResponseEntity<RevocarSesionesUsuarioResponse> revocarSesiones(@PathVariable("id") Long usuarioId) {
        int sesionesRevocadas = usuarioService.revocarSesiones(usuarioId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new RevocarSesionesUsuarioResponse(usuarioId, sesionesRevocadas));
    }

    @GetMapping("/{id}/sesiones")
    public ResponseEntity<SesionesUsuarioResponse> listarSesionesUsuario(@PathVariable("id") Long usuarioId) {
        var actor = IdentidadSesion.actual();
        var sesiones = usuarioService.listarSesionesUsuario(usuarioId, actor.sesionId());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new SesionesUsuarioResponse(usuarioId, sesiones));
    }

    @DeleteMapping("/{id}/sesiones/{sesionId}")
    public ResponseEntity<RevocarSesionUsuarioResponse> revocarSesionUsuario(
            @PathVariable("id") Long usuarioId,
            @PathVariable("sesionId") String sesionId) {
        boolean revocada = usuarioService.revocarSesionUsuario(usuarioId, sesionId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new RevocarSesionUsuarioResponse(usuarioId, sesionId.trim(), revocada));
    }

    @PatchMapping("/{id}/estado")
    public ResponseEntity<String> cambiarEstado(
            @PathVariable("id") Long usuarioId,
            @Valid @RequestBody UsuarioEstadoRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String clave) {
        var actor = IdentidadSesion.actual();
        var resultado = cambios.cambiarEstado(clave, actor.usuarioId(), actor.sesionId(), usuarioId,
                request.activo(), actor.jwtExpiraEn());
        return ResponseEntity.status(resultado.codigo())
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_JSON)
                .body(resultado.cuerpo());
    }

    @PatchMapping("/{id}/rol")
    public ResponseEntity<String> cambiarRol(
            @PathVariable("id") Long usuarioId,
            @Valid @RequestBody UsuarioRolRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String clave) {
        var actor = IdentidadSesion.actual();
        var resultado = cambios.cambiarRol(clave, actor.usuarioId(), actor.sesionId(), usuarioId,
                request.rolId(), actor.jwtExpiraEn());
        return ResponseEntity.status(resultado.codigo())
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_JSON)
                .body(resultado.cuerpo());
    }

    @PatchMapping("/{id}/empresa")
    public ResponseEntity<UsuarioResumenResponse> cambiarEmpresa(
            @PathVariable("id") Long usuarioId,
            @Valid @RequestBody UsuarioEmpresaRequest request) {
        Usuario actualizado = usuarioService.actualizarEmpresa(usuarioId, request.empresaId());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(UsuarioResumenResponse.from(actualizado));
    }

    @GetMapping("/operaciones/cambio")
    public ResponseEntity<CambioUsuarioTransacciones.Consulta> consultarOperacion(@RequestParam String clave) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(cambios.consultar(clave, IdentidadSesion.actual().usuarioId()));
    }

    @Schema(description = "Respuesta al registrar un nuevo usuario")
    public record UsuarioRegistradoResponse(
            @Schema(description = "Mensaje de confirmación", example = "Usuario registrado correctamente")
            String mensaje,
            @Schema(description = "Identificador del usuario creado", example = "2")
            Long idUsuario,
            @Schema(description = "Identificador de la persona asociada", example = "5")
            Long idPersona,
            @Schema(description = "Nombre del rol asignado", example = "SOLICITANTE")
            String rol,
            @Schema(description = "Estado inicial del usuario (1 = activo, 0 = inactivo)", example = "1")
            Integer activo,
            @Schema(description = "Identificador de la empresa corporativa vinculada al usuario (null si no tiene)", example = "1", nullable = true)
            Long empresaId) {
    }

    @Schema(description = "Resultado de revocar todas las sesiones de un usuario")
    public record RevocarSesionesUsuarioResponse(
            @Schema(description = "Identificador del usuario", example = "2")
            Long usuarioId,
            @Schema(description = "Cantidad de sesiones revocadas", example = "3")
            int sesionesRevocadas) {
    }

    @Schema(description = "Listado de sesiones activas de un usuario específico")
    public record SesionesUsuarioResponse(
            @Schema(description = "Identificador del usuario", example = "2")
            Long usuarioId,
            @Schema(description = "Sesiones vigentes del usuario")
            List<UsuarioService.ResumenSesion> sesiones) {
    }

    @Schema(description = "Resultado de revocar una sesión específica de un usuario")
    public record RevocarSesionUsuarioResponse(
            @Schema(description = "Identificador del usuario", example = "2")
            Long usuarioId,
            @Schema(description = "Identificador de la sesión revocada", example = "550e8400-e29b-41d4-a716-446655440000")
            String sesionId,
            @Schema(description = "Indica si la sesión estaba activa y fue revocada", example = "true")
            boolean revocada) {
    }
}
