package com.belmonte.viajes_service.controller;

import com.belmonte.viajes_service.dto.QrEmitidoResponse;
import com.belmonte.viajes_service.dto.QrJwksResponse;
import com.belmonte.viajes_service.dto.QrVerificacionResponse;
import com.belmonte.viajes_service.dto.QrVerificarRequest;
import com.belmonte.viajes_service.security.SecretValidation;
import com.belmonte.viajes_service.service.QrTrasladoService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/traslados")
@Tag(name = "QR de Traslados", description = "Emisión, claves públicas JWKS y verificación de códigos QR firmados")
public class QrTrasladoController {

    private final QrTrasladoService qrTrasladoService;
    private final SecretKey jwtKey;

    public QrTrasladoController(
            QrTrasladoService qrTrasladoService,
            @Value("${jwt.secret}") String secret) {
        this.qrTrasladoService = qrTrasladoService;
        String validatedSecret = SecretValidation.requireStrongSecret("jwt.secret", secret);
        try {
            byte[] keyBytes = MessageDigest.getInstance("SHA-256")
                    .digest(validatedSecret.getBytes(StandardCharsets.UTF_8));
            this.jwtKey = Keys.hmacShaKeyFor(keyBytes);
        } catch (Exception exception) {
            throw new IllegalStateException("No se pudo configurar JWT", exception);
        }
    }

    @GetMapping("/qr/keys")
    @SecurityRequirements
    @Operation(
            summary = "Obtener claves públicas JWKS para verificar códigos QR",
            description = "Expone las claves públicas EC P-256 activas y en rotación (con kid) para verificación local/offline de firmas ES256.")
    public ResponseEntity<QrJwksResponse> obtenerClavesPublicas() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePublic())
                .body(qrTrasladoService.obtenerClavesPublicas());
    }

    @PostMapping("/{id}/qr")
    @Operation(
            summary = "Emitir código QR firmado para un traslado",
            description = "Emite un token JWS compacto firmado con ES256 para traslados en estado ASIGNADO o EN_CURSO.")
    public ResponseEntity<QrEmitidoResponse> emitirQr(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        Long usuarioId = usuarioId(authorization);
        QrEmitidoResponse respuesta = qrTrasladoService.emitirQr(id, usuarioId, hasRole("ADMINISTRADOR"));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(respuesta);
    }

    @PostMapping("/{id}/qr/verificar")
    @Operation(
            summary = "Verificar código QR firmado en línea",
            description = "Verificación de lectura repetible: valida firma ES256, vigencia, correspondencia y estado actual, sin consumir el jti ni cambiar el traslado. Los cambios de estado se realizan por sus rutas específicas.")
    public ResponseEntity<QrVerificacionResponse> verificarQr(
            @PathVariable Long id,
            @Valid @RequestBody QrVerificarRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        Long usuarioId = usuarioId(authorization);
        QrVerificacionResponse respuesta = qrTrasladoService.verificarQr(
                id, request.qrToken(), usuarioId, hasRole("ADMINISTRADOR"));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(respuesta);
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<Map<String, String>> solicitudInvalida() {
        return ResponseEntity.badRequest()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Solicitud de QR invalida"));
    }

    private Long usuarioId(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token requerido");
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(jwtKey)
                    .build()
                    .parseSignedClaims(authorization.substring(7))
                    .getPayload();
            Object usuarioId = claims.get("usuarioId");
            if (usuarioId instanceof Number number) {
                return number.longValue();
            }
            throw new IllegalArgumentException("usuarioId invalido");
        } catch (RuntimeException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token invalido");
        }
    }

    private boolean hasRole(String role) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(authority -> authority.equals("ROLE_" + role));
    }
}
