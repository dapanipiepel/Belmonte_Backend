package com.belmonte.viajes_service.service;

import com.belmonte.viajes_service.dto.QrEmitidoResponse;
import com.belmonte.viajes_service.dto.QrJwksResponse;
import com.belmonte.viajes_service.dto.QrVerificacionResponse;
import com.belmonte.viajes_service.model.Traslado;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.SignatureException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.interfaces.ECPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Date;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class QrTrasladoService {

    public static final int SCHEMA_VERSION = 1;
    public static final String TOKEN_TYPE = "belmonte-qr+jwt";
    public static final String ALGORITHM = "ES256";
    public static final Set<String> ESTADOS_PERMITIDOS = Set.of("ASIGNADO", "EN_CURSO");

    public static final String MOTIVO_OK = "OK";
    public static final String MOTIVO_TOKEN_INVALIDO = "TOKEN_INVALIDO";
    public static final String MOTIVO_CLAVE_DESCONOCIDA = "CLAVE_DESCONOCIDA";
    public static final String MOTIVO_FIRMA_INVALIDA = "FIRMA_INVALIDA";
    public static final String MOTIVO_TOKEN_EXPIRADO = "TOKEN_EXPIRADO";
    public static final String MOTIVO_TRASLADO_NO_COINCIDE = "TRASLADO_NO_COINCIDE";
    public static final String MOTIVO_ESTADO_TRASLADO_INVALIDO = "ESTADO_TRASLADO_INVALIDO";
    public static final String MOTIVO_CONDUCTOR_NO_COINCIDE = "CONDUCTOR_NO_COINCIDE";

    private static final long MIN_TTL_SECONDS = 60;
    private static final long MAX_TTL_SECONDS = 86_400;

    private final TrasladoService trasladoService;
    private final QrSigningKeyManager keyManager;
    private final ObjectMapper objectMapper;
    private final String issuer;
    private final String audience;
    private final long ttlSeconds;
    private final Clock clock;

    @Autowired
    public QrTrasladoService(
            TrasladoService trasladoService,
            QrSigningKeyManager keyManager,
            ObjectMapper objectMapper,
            @Value("${qr.signing.issuer:belmonte-viajes-service}") String issuer,
            @Value("${qr.signing.audience:belmonte-qr-verifier}") String audience,
            @Value("${qr.signing.ttl-seconds:900}") long ttlSeconds) {
        this(trasladoService, keyManager, objectMapper, issuer, audience, ttlSeconds, Clock.systemUTC());
    }

    public QrTrasladoService(
            TrasladoService trasladoService,
            QrSigningKeyManager keyManager,
            ObjectMapper objectMapper,
            String issuer,
            String audience,
            long ttlSeconds,
            Clock clock) {
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalStateException("qr.signing.issuer no puede estar vacio");
        }
        if (audience == null || audience.isBlank()) {
            throw new IllegalStateException("qr.signing.audience no puede estar vacio");
        }
        if (ttlSeconds < MIN_TTL_SECONDS || ttlSeconds > MAX_TTL_SECONDS) {
            throw new IllegalStateException(
                    "qr.signing.ttl-seconds debe estar entre " + MIN_TTL_SECONDS + " y " + MAX_TTL_SECONDS);
        }
        this.trasladoService = trasladoService;
        this.keyManager = keyManager;
        this.objectMapper = objectMapper;
        this.issuer = issuer.trim();
        this.audience = audience.trim();
        this.ttlSeconds = ttlSeconds;
        this.clock = clock;
    }

    public QrJwksResponse obtenerClavesPublicas() {
        return keyManager.jwks();
    }

    public QrEmitidoResponse emitirQr(Long trasladoId, Long actorUsuarioId, boolean esAdmin) {
        Traslado traslado = buscarYAutorizar(trasladoId, actorUsuarioId, esAdmin);
        String estadoActual = trasladoService.estadoActual(traslado);
        if (!ESTADOS_PERMITIDOS.contains(estadoActual) || traslado.getConductorId() == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Solo se puede emitir QR para traslados en estado ASIGNADO o EN_CURSO");
        }

        Instant ahora = clock.instant();
        Instant expiracion = ahora.plusSeconds(ttlSeconds);
        String jti = UUID.randomUUID().toString();
        String kid = keyManager.activeKid();

        String qrToken = Jwts.builder()
                .header()
                .type(TOKEN_TYPE)
                .keyId(kid)
                .and()
                .issuer(issuer)
                .audience().add(audience).and()
                .subject("traslado:" + traslado.getId())
                .id(jti)
                .issuedAt(Date.from(ahora))
                .expiration(Date.from(expiracion))
                .claim("ver", SCHEMA_VERSION)
                .claim("trasladoId", traslado.getId())
                .claim("conductorId", traslado.getConductorId())
                .claim("usuarioId", actorUsuarioId)
                .signWith(keyManager.activePrivateKey(), Jwts.SIG.ES256)
                .compact();

        return new QrEmitidoResponse(
                qrToken,
                traslado.getId(),
                traslado.getConductorId(),
                kid,
                jti,
                OffsetDateTime.ofInstant(ahora, ZoneOffset.UTC),
                OffsetDateTime.ofInstant(expiracion, ZoneOffset.UTC),
                ttlSeconds,
                SCHEMA_VERSION);
    }

    public QrVerificacionResponse verificarQr(Long trasladoId, String qrToken, Long actorUsuarioId, boolean esAdmin) {
        Traslado traslado = buscarYAutorizar(trasladoId, actorUsuarioId, esAdmin);
        String estadoActual = trasladoService.estadoActual(traslado);
        OffsetDateTime verificadoEn = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);

        if (qrToken == null || qrToken.isBlank()) {
            return resultadoInvalido(MOTIVO_TOKEN_INVALIDO, traslado, estadoActual, null, null, null, verificadoEn);
        }

        String token = qrToken.trim();
        Optional<HeaderInfo> headerInfo = parseHeader(token);
        if (headerInfo.isEmpty()) {
            return resultadoInvalido(MOTIVO_TOKEN_INVALIDO, traslado, estadoActual, null, null, null, verificadoEn);
        }

        HeaderInfo header = headerInfo.get();
        if (!ALGORITHM.equals(header.alg()) || !TOKEN_TYPE.equals(header.typ())
                || header.kid() == null || header.kid().isBlank()) {
            return resultadoInvalido(MOTIVO_TOKEN_INVALIDO, traslado, estadoActual, header.kid(), null, null, verificadoEn);
        }

        Optional<ECPublicKey> publicKey = keyManager.publicKeyFor(header.kid());
        if (publicKey.isEmpty()) {
            return resultadoInvalido(MOTIVO_CLAVE_DESCONOCIDA, traslado, estadoActual, header.kid(), null, null, verificadoEn);
        }

        Claims claims;
        try {
            claims = Jwts.parser()
                    .clock(() -> Date.from(clock.instant()))
                    .verifyWith(publicKey.get())
                    .requireIssuer(issuer)
                    .requireAudience(audience)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (ExpiredJwtException expired) {
            Claims expiredClaims = expired.getClaims();
            String jti = expiredClaims != null ? expiredClaims.getId() : null;
            OffsetDateTime exp = expiredClaims != null && expiredClaims.getExpiration() != null
                    ? OffsetDateTime.ofInstant(expiredClaims.getExpiration().toInstant(), ZoneOffset.UTC)
                    : null;
            return resultadoInvalido(MOTIVO_TOKEN_EXPIRADO, traslado, estadoActual, header.kid(), jti, exp, verificadoEn);
        } catch (SignatureException signatureException) {
            return resultadoInvalido(MOTIVO_FIRMA_INVALIDA, traslado, estadoActual, header.kid(), null, null, verificadoEn);
        } catch (JwtException | IllegalArgumentException exception) {
            return resultadoInvalido(MOTIVO_TOKEN_INVALIDO, traslado, estadoActual, header.kid(), null, null, verificadoEn);
        }

        String jti = claims.getId();
        OffsetDateTime expiresAt = claims.getExpiration() == null
                ? null
                : OffsetDateTime.ofInstant(claims.getExpiration().toInstant(), ZoneOffset.UTC);

        if (!esUuidValido(jti) || expiresAt == null || claims.getIssuedAt() == null) {
            return resultadoInvalido(MOTIVO_TOKEN_INVALIDO, traslado, estadoActual, header.kid(), jti, expiresAt, verificadoEn);
        }

        Integer ver = asInteger(claims.get("ver"));
        Long tokenTrasladoId = asLong(claims.get("trasladoId"));
        Long tokenConductorId = asLong(claims.get("conductorId"));
        Long tokenUsuarioId = asLong(claims.get("usuarioId"));
        if (ver == null || ver != SCHEMA_VERSION
                || tokenTrasladoId == null || tokenTrasladoId <= 0
                || tokenConductorId == null || tokenConductorId <= 0
                || tokenUsuarioId == null || tokenUsuarioId <= 0
                || !("traslado:" + tokenTrasladoId).equals(claims.getSubject())) {
            return resultadoInvalido(MOTIVO_TOKEN_INVALIDO, traslado, estadoActual, header.kid(), jti, expiresAt, verificadoEn);
        }

        if (!traslado.getId().equals(tokenTrasladoId)) {
            return resultadoInvalido(MOTIVO_TRASLADO_NO_COINCIDE, traslado, estadoActual, header.kid(), jti, expiresAt, verificadoEn);
        }

        if (!ESTADOS_PERMITIDOS.contains(estadoActual)) {
            return resultadoInvalido(MOTIVO_ESTADO_TRASLADO_INVALIDO, traslado, estadoActual, header.kid(), jti, expiresAt, verificadoEn);
        }

        if (traslado.getConductorId() == null || !traslado.getConductorId().equals(tokenConductorId)) {
            return resultadoInvalido(MOTIVO_CONDUCTOR_NO_COINCIDE, traslado, estadoActual, header.kid(), jti, expiresAt, verificadoEn);
        }

        return new QrVerificacionResponse(
                true,
                MOTIVO_OK,
                traslado.getId(),
                estadoActual,
                traslado.getConductorId(),
                traslado.getVehiculoId(),
                header.kid(),
                jti,
                expiresAt,
                verificadoEn);
    }

    private Traslado buscarYAutorizar(Long trasladoId, Long actorUsuarioId, boolean esAdmin) {
        Traslado traslado = trasladoService.buscar(trasladoId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Traslado no encontrado"));
        if (!esAdmin
                && !traslado.getSolicitanteId().equals(actorUsuarioId)
                && !actorUsuarioId.equals(traslado.getConductorId())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Sin permiso para operar el QR de este traslado");
        }
        return traslado;
    }

    private QrVerificacionResponse resultadoInvalido(
            String motivo,
            Traslado traslado,
            String estadoActual,
            String kid,
            String jti,
            OffsetDateTime expiresAt,
            OffsetDateTime verificadoEn) {
        return new QrVerificacionResponse(
                false,
                motivo,
                traslado.getId(),
                estadoActual,
                traslado.getConductorId(),
                traslado.getVehiculoId(),
                kid,
                jti,
                expiresAt,
                verificadoEn);
    }

    private Optional<HeaderInfo> parseHeader(String compactJws) {
        String[] parts = compactJws.split("\\.", -1);
        if (parts.length != 3 || parts[0].isBlank() || parts[1].isBlank() || parts[2].isBlank()) {
            return Optional.empty();
        }
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(parts[0]);
            JsonNode node = objectMapper.readTree(new String(decoded, StandardCharsets.UTF_8));
            if (!node.isObject()) {
                return Optional.empty();
            }
            String alg = node.hasNonNull("alg") ? node.get("alg").asString() : null;
            String typ = node.hasNonNull("typ") ? node.get("typ").asString() : null;
            String kid = node.hasNonNull("kid") ? node.get("kid").asString() : null;
            return Optional.of(new HeaderInfo(alg, typ, kid));
        } catch (Exception exception) {
            return Optional.empty();
        }
    }

    private static boolean esUuidValido(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        try {
            UUID.fromString(value);
            return true;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static Long asLong(Object value) {
        return value instanceof Number number ? number.longValue() : null;
    }

    private static Integer asInteger(Object value) {
        return value instanceof Number number ? number.intValue() : null;
    }

    private record HeaderInfo(String alg, String typ, String kid) {}
}
