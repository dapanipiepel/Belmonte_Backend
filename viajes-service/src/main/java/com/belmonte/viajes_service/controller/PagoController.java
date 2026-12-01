package com.belmonte.viajes_service.controller;

import com.belmonte.viajes_service.dto.ConfirmarPagoWebpayRequest;
import com.belmonte.viajes_service.dto.IniciarPagoWebpayRequest;
import com.belmonte.viajes_service.dto.IniciarPagoWebpayResponse;
import com.belmonte.viajes_service.dto.PagoResponse;
import com.belmonte.viajes_service.security.SecretValidation;
import com.belmonte.viajes_service.service.PagoService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import javax.crypto.SecretKey;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/pagos/webpay")
@Tag(name = "Pagos Webpay", description = "Procesamiento de pagos en ambiente de pruebas Webpay Plus y emision de boleta")
public class PagoController {

    private final PagoService pagoService;
    private final SecretKey jwtKey;

    public PagoController(PagoService pagoService, @Value("${jwt.secret}") String secret) {
        this.pagoService = pagoService;
        String validatedSecret = SecretValidation.requireStrongSecret("jwt.secret", secret);
        try {
            byte[] keyBytes = MessageDigest.getInstance("SHA-256")
                    .digest(validatedSecret.getBytes(StandardCharsets.UTF_8));
            this.jwtKey = Keys.hmacShaKeyFor(keyBytes);
        } catch (Exception exception) {
            throw new IllegalStateException("No se pudo configurar JWT", exception);
        }
    }

    @PostMapping("/iniciar")
    @Operation(
            summary = "Iniciar transaccion de pago en Webpay Plus (ambiente de pruebas)",
            description = "Exige administrador vinculado a la empresa del traslado. Retorna URL y token transitorio sin almacenarlo en base de datos.")
    public ResponseEntity<IniciarPagoWebpayResponse> iniciar(
            @Valid @RequestBody IniciarPagoWebpayRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        Long usuarioId = usuarioId(authorization);
        IniciarPagoWebpayResponse response = pagoService.iniciarPagoWebpay(
                request, usuarioId, hasRole("ADMINISTRADOR"));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    @PostMapping("/confirmar")
    @Operation(
            summary = "Confirmar transaccion Webpay Plus y emitir boleta",
            description = "Confirma el pago en Transbank sandbox, persiste APROBADO/RECHAZADO sin guardar token ni codigo de autorizacion, y genera numero de boleta unico al aprobar.")
    public ResponseEntity<PagoResponse> confirmar(
            @Valid @RequestBody ConfirmarPagoWebpayRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        Long usuarioId = usuarioId(authorization);
        PagoResponse response = pagoService.confirmarPagoWebpay(
                request, usuarioId, hasRole("ADMINISTRADOR"));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<Map<String, String>> solicitudInvalida() {
        return ResponseEntity.badRequest()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Solicitud de pago invalida"));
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
