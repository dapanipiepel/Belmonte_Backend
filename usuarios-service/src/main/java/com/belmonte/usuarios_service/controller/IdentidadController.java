package com.belmonte.usuarios_service.controller;

import com.belmonte.usuarios_service.dto.MensajeResponse;
import com.belmonte.usuarios_service.repository.UsuarioRepository;
import com.belmonte.usuarios_service.security.IdentidadSesion;
import com.belmonte.usuarios_service.security.LimiteIdentidad;
import com.belmonte.usuarios_service.security.TrustedProxyClientIpResolver;
import com.belmonte.usuarios_service.service.CorreoIdentidadService;
import com.belmonte.usuarios_service.service.InvitacionService;
import com.belmonte.usuarios_service.service.NormalizadorPasajero;
import com.belmonte.usuarios_service.service.RecuperacionPasswordService;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mail.MailException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class IdentidadController {
    private static final Logger log = LoggerFactory.getLogger(IdentidadController.class);
    private final InvitacionService invitaciones;
    private final RecuperacionPasswordService recuperaciones;
    private final UsuarioRepository usuarios;
    private final CorreoIdentidadService correo;
    private final LimiteIdentidad limite;
    private final TrustedProxyClientIpResolver clientIpResolver;

    public IdentidadController(InvitacionService invitaciones, RecuperacionPasswordService recuperaciones,
            UsuarioRepository usuarios, CorreoIdentidadService correo, LimiteIdentidad limite,
            TrustedProxyClientIpResolver clientIpResolver) {
        this.invitaciones = invitaciones;
        this.recuperaciones = recuperaciones;
        this.usuarios = usuarios;
        this.correo = correo;
        this.limite = limite;
        this.clientIpResolver = clientIpResolver;
    }

    @PostMapping("/api/invitaciones")
    public ResponseEntity<InvitacionEmitidaResponse> invitar(@Valid @RequestBody InvitacionRequest request,
            Authentication authentication) {
        IdentidadSesion actor = IdentidadSesion.desde(authentication);
        var enlace = invitaciones.emitir(actor, request.personaId(), request.rolId());
        try {
            correo.invitacion(enlace.email(), enlace.token());
        } catch (MailException exception) {
            log.warn("No se pudo enviar el correo de invitacion: {}", exception.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "No se pudo enviar la invitacion");
        }
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(new InvitacionEmitidaResponse(enlace.idInvitacion(), enlace.fechaExpiracion()));
    }

    @GetMapping("/api/invitaciones")
    public ResponseEntity<List<InvitacionService.ResumenInvitacion>> listarInvitaciones(
            @RequestParam(required = false) Long personaId,
            Authentication authentication) {
        IdentidadSesion actor = IdentidadSesion.desde(authentication);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(invitaciones.listar(actor, personaId));
    }

    @PostMapping("/api/invitaciones/{id}/revocar")
    public ResponseEntity<InvitacionService.Revocacion> revocarInvitacion(
            @PathVariable("id") Long invitacionId,
            Authentication authentication) {
        IdentidadSesion actor = IdentidadSesion.desde(authentication);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(invitaciones.revocarPorId(actor, invitacionId));
    }

    @PostMapping("/api/invitaciones/personas/{personaId}/revocar")
    public ResponseEntity<RevocarInvitacionesPersonaResponse> revocarInvitacionesPersona(
            @PathVariable Long personaId,
            Authentication authentication) {
        IdentidadSesion actor = IdentidadSesion.desde(authentication);
        int revocadas = invitaciones.revocarPorPersona(actor, personaId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new RevocarInvitacionesPersonaResponse(personaId, revocadas));
    }

    @PostMapping("/api/usuarios/correo-prueba")
    public ResponseEntity<CorreoPruebaResponse> enviarCorreoPrueba(
            @Valid @RequestBody CorreoPruebaRequest request,
            Authentication authentication) {
        IdentidadSesion actor = IdentidadSesion.desde(authentication);
        OffsetDateTime ahora = invitaciones.exigirSesionAdminVigente(actor);
        String emailNormalizado;
        try {
            emailNormalizado = NormalizadorPasajero.normalizarCorreo(request.email());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage());
        }
        try {
            correo.prueba(emailNormalizado, ahora);
        } catch (MailException exception) {
            log.warn("No se pudo enviar el correo de prueba: {}", exception.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "No se pudo enviar el correo de prueba");
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new CorreoPruebaResponse("Correo de prueba enviado", emailNormalizado));
    }

    @PostMapping("/api/auth/activar")
    public ResponseEntity<MensajeResponse> activar(@Valid @RequestBody TokenRequest request,
            HttpServletRequest servletRequest) {
        limite.comprobar(clientIpResolver.resolverIpCliente(servletRequest));
        invitaciones.activar(request.token(), request.password());
        return respuesta(HttpStatus.OK, "Cuenta activada");
    }

    @PostMapping("/api/auth/recuperacion")
    public ResponseEntity<MensajeResponse> solicitar(@Valid @RequestBody CorreoRequest request,
            HttpServletRequest servletRequest) {
        limite.comprobar(clientIpResolver.resolverIpCliente(servletRequest));
        usuarios.findIdByEmail(request.email().trim()).ifPresent(id -> {
            try {
                var enlace = recuperaciones.emitirParaEmail(id, request.email().trim());
                correo.recuperacion(request.email().trim(), enlace.token());
            } catch (ResponseStatusException exception) {
                if (exception.getStatusCode().value() != 404) throw exception;
            } catch (MailException exception) {
                log.warn("No se pudo enviar el correo de recuperacion: {}", exception.getClass().getSimpleName());
            }
        });
        return respuesta(HttpStatus.ACCEPTED, "Si la cuenta esta disponible, recibira un correo");
    }

    @PostMapping("/api/auth/recuperacion/cambiar")
    public ResponseEntity<MensajeResponse> cambiar(@Valid @RequestBody TokenRequest request,
            HttpServletRequest servletRequest) {
        limite.comprobar(clientIpResolver.resolverIpCliente(servletRequest));
        recuperaciones.cambiarPassword(request.token(), request.password());
        return respuesta(HttpStatus.OK, "Contrasena actualizada");
    }

    private ResponseEntity<MensajeResponse> respuesta(HttpStatus status, String mensaje) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(new MensajeResponse(mensaje));
    }

    @Schema(description = "Datos para emitir una invitación de activación de cuenta")
    public record InvitacionRequest(
            @Schema(description = "ID de la persona a invitar", example = "5")
            @NotNull @Positive Long personaId,
            @Schema(description = "ID del rol a asignar", example = "2")
            @NotNull @Positive Long rolId) {}

    @Schema(description = "Correo electrónico para solicitar recuperación de contraseña")
    public record CorreoRequest(
            @Schema(description = "Correo electrónico del usuario", example = "usuario@belmonte.cl")
            @NotBlank @Email @Size(max = 120) String email) {}

    @Schema(description = "Destinatario para envío de correo de prueba SMTP")
    public record CorreoPruebaRequest(
            @Schema(description = "Correo electrónico de destino", example = "admin@belmonte.cl")
            @NotBlank @Size(max = 160) String email) {}

    @Schema(description = "Token de activación o recuperación junto con la nueva contraseña")
    public record TokenRequest(
            @Schema(description = "Token recibido por correo", example = "9f86d081884c7d659a2feaa0c55ad015")
            @NotBlank @Size(max = 128) String token,
            @Schema(description = "Nueva contraseña (mínimo 8 caracteres, máximo 72 bytes UTF-8)", example = "NuevaClave123!")
            @NotBlank @Size(min = 8, max = 72) String password) {
        @Override
        public String toString() {
            return "TokenRequest[***]";
        }
    }

    @Schema(description = "Confirmación de invitación emitida")
    public record InvitacionEmitidaResponse(
            @Schema(description = "ID de la invitación generada", example = "10")
            Long idInvitacion,
            @Schema(description = "Fecha y hora de expiración de la invitación", example = "2026-11-30T23:59:59Z")
            OffsetDateTime fechaExpiracion) {}

    @Schema(description = "Resultado de revocar invitaciones pendientes de una persona")
    public record RevocarInvitacionesPersonaResponse(
            @Schema(description = "ID de la persona", example = "5")
            Long personaId,
            @Schema(description = "Cantidad de invitaciones revocadas", example = "1")
            int invitacionesRevocadas) {}

    @Schema(description = "Confirmación de envío de correo de prueba")
    public record CorreoPruebaResponse(
            @Schema(description = "Mensaje de confirmación", example = "Correo de prueba enviado")
            String mensaje,
            @Schema(description = "Correo destinatario normalizado", example = "admin@belmonte.cl")
            String destinatario) {}
}
