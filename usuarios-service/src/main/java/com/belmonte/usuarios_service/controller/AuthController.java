package com.belmonte.usuarios_service.controller;

import com.belmonte.usuarios_service.dto.AuthSesionResponse;
import com.belmonte.usuarios_service.dto.LoginRequest;
import com.belmonte.usuarios_service.dto.MensajeResponse;
import com.belmonte.usuarios_service.repository.SesionUsuarioRepository;
import com.belmonte.usuarios_service.service.JwtService;
import com.belmonte.usuarios_service.service.UsuarioService;
import com.belmonte.usuarios_service.service.RelojBaseDatos;
import com.belmonte.usuarios_service.security.IdentidadSesion;
import com.belmonte.usuarios_service.security.InternalApiAuthentication;
import com.belmonte.usuarios_service.security.LimiteIdentidad;
import com.belmonte.usuarios_service.security.PoliticaPassword;
import com.belmonte.usuarios_service.security.TrustedProxyClientIpResolver;
import io.jsonwebtoken.JwtException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Locale;
import org.springframework.dao.DataAccessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);
    private final UsuarioService usuarioService;
    private final SesionUsuarioRepository sesionRepository;
    private final JwtService jwtService;
    private final InternalApiAuthentication internalApiAuthentication;
    private final RelojBaseDatos reloj;
    private final LimiteIdentidad limite;
    private final TrustedProxyClientIpResolver clientIpResolver;

    public AuthController(UsuarioService usuarioService,
                          SesionUsuarioRepository sesionRepository,
                          JwtService jwtService,
                          InternalApiAuthentication internalApiAuthentication,
                          RelojBaseDatos reloj,
                          LimiteIdentidad limite,
                          TrustedProxyClientIpResolver clientIpResolver) {
        this.usuarioService = usuarioService;
        this.sesionRepository = sesionRepository;
        this.jwtService = jwtService;
        this.internalApiAuthentication = internalApiAuthentication;
        this.reloj = reloj;
        this.limite = limite;
        this.clientIpResolver = clientIpResolver;
    }

    @PostMapping("/login")
    public ResponseEntity<AuthSesionResponse> login(
            @Valid @RequestBody LoginRequest credentials,
            HttpServletRequest servletRequest) {
        String emailNormalizado = credentials.email().trim().toLowerCase(Locale.ROOT);
        String password = credentials.password();
        PoliticaPassword.exigirLimiteBytesLogin(password);
        limite.comprobarLogin(clientIpResolver.resolverIpCliente(servletRequest), emailNormalizado);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(AuthSesionResponse.from(usuarioService.iniciarSesion(emailNormalizado, password)));
    }

    @PostMapping("/renovar")
    public ResponseEntity<AuthSesionResponse> renovar(Authentication authentication) {
        IdentidadSesion actor = IdentidadSesion.desde(authentication);
        try {
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .body(AuthSesionResponse.from(usuarioService.renovarSesion(actor)));
        } catch (DataAccessException exception) {
            log.warn("No se pudo renovar la sesion: {}", exception.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Validacion de sesion no disponible");
        }
    }

    @GetMapping("/sesiones")
    public ResponseEntity<SesionesPropiasResponse> listarSesiones(Authentication authentication) {
        IdentidadSesion actor = IdentidadSesion.desde(authentication);
        var sesiones = usuarioService.listarSesionesPropias(actor);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new SesionesPropiasResponse(actor.sesionId(), sesiones));
    }

    @PostMapping("/sesiones/revocar-otras")
    public ResponseEntity<RevocarOtrasSesionesResponse> revocarOtrasSesiones(Authentication authentication) {
        IdentidadSesion actor = IdentidadSesion.desde(authentication);
        int revocadas = usuarioService.revocarOtrasSesiones(actor);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new RevocarOtrasSesionesResponse(actor.sesionId(), revocadas));
    }

    @DeleteMapping("/sesiones/{sesionId}")
    public ResponseEntity<RevocarSesionPropiaResponse> revocarSesionPropia(
            @PathVariable String sesionId,
            Authentication authentication) {
        IdentidadSesion actor = IdentidadSesion.desde(authentication);
        boolean revocada = usuarioService.revocarSesionPropia(actor, sesionId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new RevocarSesionPropiaResponse(sesionId.trim(), revocada));
    }

    @GetMapping("/sessions/{sessionId}/validate")
    public Map<String, Object> validateSession(
            @PathVariable String sessionId,
            @RequestHeader(value = "X-Belmonte-Internal-Secret", required = false)
            String suppliedSecret,
            @RequestParam(value = "jwtExpiraEn", required = false) Long jwtExpiraEn) {
        internalApiAuthentication.requireValidSecret(suppliedSecret);

        boolean active;
        try {
            active = sesionRepository
                    .findActivaResumen(sessionId)
                    .filter(session -> {
                        Instant ahora = reloj.ahora().toInstant();
                        return session.vigenteEn(ahora)
                                && (jwtExpiraEn == null || Instant.ofEpochMilli(jwtExpiraEn).isAfter(ahora));
                    })
                    .isPresent();
        } catch (DataAccessException exception) {
            log.warn("No se pudo consultar la sesion o el reloj de base de datos: {}",
                    exception.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Validacion de sesion no disponible");
        }

        if (!active) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion revocada o vencida");
        }
        return Map.of("active", true);
    }

    @PostMapping("/logout")
    public ResponseEntity<MensajeResponse> logout(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token requerido");
        }

        String sessionId;
        try {
            sessionId = jwtService.parseToken(authorization.substring(7), reloj.ahora().toInstant()).get("sessionId", String.class);
        } catch (DataAccessException exception) {
            log.warn("No se pudo consultar el reloj de base de datos: {}", exception.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Validacion de sesion no disponible");
        } catch (JwtException | IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token invalido");
        }
        if (sessionId == null || sessionId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token invalido");
        }
        usuarioService.cerrarSesion(sessionId);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new MensajeResponse("Sesion cerrada"));
    }

    @Schema(description = "Listado de sesiones activas del usuario autenticado")
    public record SesionesPropiasResponse(
            @Schema(description = "Identificador de la sesión actual", example = "550e8400-e29b-41d4-a716-446655440000")
            String sesionActualId,
            @Schema(description = "Sesiones vigentes del usuario")
            List<UsuarioService.ResumenSesion> sesiones) {
    }

    @Schema(description = "Resultado de revocar otras sesiones del usuario autenticado")
    public record RevocarOtrasSesionesResponse(
            @Schema(description = "Identificador de la sesión actual que permanece activa", example = "550e8400-e29b-41d4-a716-446655440000")
            String sesionActualId,
            @Schema(description = "Cantidad de sesiones revocadas", example = "2")
            int sesionesRevocadas) {
    }

    @Schema(description = "Resultado de revocar una sesión propia específica")
    public record RevocarSesionPropiaResponse(
            @Schema(description = "Identificador de la sesión revocada", example = "550e8400-e29b-41d4-a716-446655440000")
            String sesionId,
            @Schema(description = "Indica si la sesión estaba activa y fue revocada", example = "true")
            boolean revocada) {
    }
}
