package com.belmonte.viajes_service;

import com.belmonte.viajes_service.dto.QrEmitidoResponse;
import com.belmonte.viajes_service.dto.QrJwksResponse;
import com.belmonte.viajes_service.dto.QrVerificacionResponse;
import com.belmonte.viajes_service.model.Traslado;
import com.belmonte.viajes_service.model.Ubicacion;
import com.belmonte.viajes_service.service.QrSigningKeyManager;
import com.belmonte.viajes_service.service.QrTrasladoService;
import com.belmonte.viajes_service.service.TrasladoService;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.security.KeyPair;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Date;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class QrTrasladoServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void derivaClavePublicaExactaYParseaPemConRotacion() {
        KeyPair activa = QrSigningKeyManager.generateEphemeralP256KeyPair();
        KeyPair previa = QrSigningKeyManager.generateEphemeralP256KeyPair();

        ECPublicKey derivada = QrSigningKeyManager.derivePublicKey((ECPrivateKey) activa.getPrivate());
        assertEquals(((ECPublicKey) activa.getPublic()).getW(), derivada.getW());

        String privatePem = "-----BEGIN PRIVATE KEY-----\\n"
                + Base64.getEncoder().encodeToString(activa.getPrivate().getEncoded())
                + "\\n-----END PRIVATE KEY-----";
        String previousPublicPem = "kid-prev=-----BEGIN PUBLIC KEY-----\\n"
                + Base64.getEncoder().encodeToString(previa.getPublic().getEncoded())
                + "\\n-----END PUBLIC KEY-----";

        QrSigningKeyManager manager = new QrSigningKeyManager("kid-act", privatePem, previousPublicPem, true);
        assertEquals("kid-act", manager.activeKid());
        assertTrue(manager.publicKeyFor("kid-act").isPresent());
        assertTrue(manager.publicKeyFor("kid-prev").isPresent());
        assertEquals(((ECPublicKey) activa.getPublic()).getW(), manager.publicKeyFor("kid-act").get().getW());
        assertEquals(((ECPublicKey) previa.getPublic()).getW(), manager.publicKeyFor("kid-prev").get().getW());

        QrJwksResponse jwks = manager.jwks();
        assertEquals(2, jwks.keys().size());
        assertEquals("kid-act", jwks.keys().get(0).kid());
        assertEquals("kid-prev", jwks.keys().get(1).kid());
        assertEquals("EC", jwks.keys().get(0).kty());
        assertEquals("P-256", jwks.keys().get(0).crv());
        assertEquals("ES256", jwks.keys().get(0).alg());
        assertEquals("sig", jwks.keys().get(0).use());

        assertThrows(IllegalStateException.class,
                () -> new QrSigningKeyManager("kid-act", "", "", true));
    }

    @Test
    void emiteYVerificaQrValidoSinPii() {
        Instant baseTime = Instant.parse("2026-12-01T12:00:00Z");
        Traslado traslado = trasladoAsignado(42L, 7L, 10L, 5L);
        TrasladoService trasladoService = mock(TrasladoService.class);
        when(trasladoService.buscar(42L)).thenReturn(Optional.of(traslado));
        when(trasladoService.estadoActual(traslado)).thenReturn("ASIGNADO");

        KeyPair kp = QrSigningKeyManager.generateEphemeralP256KeyPair();
        QrSigningKeyManager keyManager = new QrSigningKeyManager("belmonte-qr-v1", kp, Map.of());
        QrTrasladoService service = new QrTrasladoService(
                trasladoService, keyManager, objectMapper,
                "belmonte-viajes-service", "belmonte-qr-verifier", 900,
                Clock.fixed(baseTime, ZoneOffset.UTC));

        QrEmitidoResponse emitido = service.emitirQr(42L, 10L, false);
        assertEquals(42L, emitido.trasladoId());
        assertEquals(10L, emitido.conductorId());
        assertEquals("belmonte-qr-v1", emitido.kid());
        assertEquals(900L, emitido.ttlSeconds());
        assertEquals(1, emitido.schemaVersion());
        assertNotNull(UUID.fromString(emitido.jti()));
        assertEquals(OffsetDateTime.ofInstant(baseTime.plusSeconds(900), ZoneOffset.UTC), emitido.expiresAt());

        var parsed = Jwts.parser()
                .clock(() -> Date.from(baseTime))
                .verifyWith(kp.getPublic())
                .build()
                .parseSignedClaims(emitido.qrToken());
        assertEquals("ES256", parsed.getHeader().getAlgorithm());
        assertEquals("belmonte-qr+jwt", parsed.getHeader().getType());
        assertEquals("belmonte-qr-v1", parsed.getHeader().getKeyId());
        assertEquals("traslado:42", parsed.getPayload().getSubject());
        assertEquals(42L, ((Number) parsed.getPayload().get("trasladoId")).longValue());
        assertEquals(10L, ((Number) parsed.getPayload().get("conductorId")).longValue());
        assertEquals(10L, ((Number) parsed.getPayload().get("usuarioId")).longValue());
        assertFalse(parsed.getPayload().containsKey("email"));
        assertFalse(parsed.getPayload().containsKey("rut"));
        assertFalse(parsed.getPayload().containsKey("telefono"));

        QrVerificacionResponse verificacion = service.verificarQr(42L, emitido.qrToken(), 7L, false);
        assertTrue(verificacion.valid());
        assertEquals(QrTrasladoService.MOTIVO_OK, verificacion.motivo());
        assertEquals(42L, verificacion.trasladoId());
        assertEquals("ASIGNADO", verificacion.estadoActual());
        assertEquals(10L, verificacion.conductorId());
        assertEquals(5L, verificacion.vehiculoId());
        assertEquals(emitido.jti(), verificacion.jti());
    }

    @Test
    void rechazaTokenExpiradoYFirmaAlterada() {
        Instant emision = Instant.parse("2026-12-01T12:00:00Z");
        Traslado traslado = trasladoAsignado(42L, 7L, 10L, 5L);
        TrasladoService trasladoService = mock(TrasladoService.class);
        when(trasladoService.buscar(42L)).thenReturn(Optional.of(traslado));
        when(trasladoService.estadoActual(traslado)).thenReturn("EN_CURSO");

        KeyPair kp = QrSigningKeyManager.generateEphemeralP256KeyPair();
        QrSigningKeyManager keyManager = new QrSigningKeyManager("belmonte-qr-v1", kp, Map.of());

        QrTrasladoService emisor = new QrTrasladoService(
                trasladoService, keyManager, objectMapper,
                "belmonte-viajes-service", "belmonte-qr-verifier", 300,
                Clock.fixed(emision, ZoneOffset.UTC));
        QrEmitidoResponse emitido = emisor.emitirQr(42L, 7L, false);

        // Expirado tras 301 segundos
        QrTrasladoService verificadorExpirado = new QrTrasladoService(
                trasladoService, keyManager, objectMapper,
                "belmonte-viajes-service", "belmonte-qr-verifier", 300,
                Clock.fixed(emision.plusSeconds(301), ZoneOffset.UTC));
        QrVerificacionResponse expirado = verificadorExpirado.verificarQr(42L, emitido.qrToken(), 10L, false);
        assertFalse(expirado.valid());
        assertEquals(QrTrasladoService.MOTIVO_TOKEN_EXPIRADO, expirado.motivo());
        assertEquals(emitido.jti(), expirado.jti());

        // Firma alterada
        String[] parts = emitido.qrToken().split("\\.");
        char flipped = parts[2].charAt(0) == 'A' ? 'B' : 'A';
        String tampered = parts[0] + "." + parts[1] + "." + flipped + parts[2].substring(1);
        QrVerificacionResponse alterada = emisor.verificarQr(42L, tampered, 10L, false);
        assertFalse(alterada.valid());
        assertEquals(QrTrasladoService.MOTIVO_FIRMA_INVALIDA, alterada.motivo());
    }

    @Test
    void soportaRotacionDeKidYRechazaClaveDesconocida() {
        Instant ahora = Instant.parse("2026-12-01T12:00:00Z");
        Traslado traslado = trasladoAsignado(55L, 7L, 10L, 5L);
        TrasladoService trasladoService = mock(TrasladoService.class);
        when(trasladoService.buscar(55L)).thenReturn(Optional.of(traslado));
        when(trasladoService.estadoActual(traslado)).thenReturn("ASIGNADO");

        KeyPair kpV1 = QrSigningKeyManager.generateEphemeralP256KeyPair();
        KeyPair kpV2 = QrSigningKeyManager.generateEphemeralP256KeyPair();
        KeyPair kpDesconocida = QrSigningKeyManager.generateEphemeralP256KeyPair();

        // Emisión con v1
        QrTrasladoService servicioV1 = new QrTrasladoService(
                trasladoService,
                new QrSigningKeyManager("belmonte-qr-v1", kpV1, Map.of()),
                objectMapper, "belmonte-viajes-service", "belmonte-qr-verifier", 900,
                Clock.fixed(ahora, ZoneOffset.UTC));
        QrEmitidoResponse tokenV1 = servicioV1.emitirQr(55L, 1L, true);

        // Rotación a v2 conservando pública de v1
        QrSigningKeyManager keyManagerRotado = new QrSigningKeyManager(
                "belmonte-qr-v2", kpV2, Map.of("belmonte-qr-v1", (ECPublicKey) kpV1.getPublic()));
        QrTrasladoService servicioV2 = new QrTrasladoService(
                trasladoService, keyManagerRotado, objectMapper,
                "belmonte-viajes-service", "belmonte-qr-verifier", 900,
                Clock.fixed(ahora.plusSeconds(30), ZoneOffset.UTC));

        // Token v1 sigue siendo válido tras rotar
        QrVerificacionResponse verifV1 = servicioV2.verificarQr(55L, tokenV1.qrToken(), 1L, true);
        assertTrue(verifV1.valid());
        assertEquals(QrTrasladoService.MOTIVO_OK, verifV1.motivo());
        assertEquals("belmonte-qr-v1", verifV1.kid());

        // Nuevo token se firma con v2
        QrEmitidoResponse tokenV2 = servicioV2.emitirQr(55L, 1L, true);
        assertEquals("belmonte-qr-v2", tokenV2.kid());
        assertTrue(servicioV2.verificarQr(55L, tokenV2.qrToken(), 1L, true).valid());

        // Token con kid desconocido es rechazado
        QrTrasladoService servicioDesconocido = new QrTrasladoService(
                trasladoService,
                new QrSigningKeyManager("belmonte-qr-v99", kpDesconocida, Map.of()),
                objectMapper, "belmonte-viajes-service", "belmonte-qr-verifier", 900,
                Clock.fixed(ahora, ZoneOffset.UTC));
        QrEmitidoResponse tokenDesconocido = servicioDesconocido.emitirQr(55L, 1L, true);
        QrVerificacionResponse verifDesconocido = servicioV2.verificarQr(55L, tokenDesconocido.qrToken(), 1L, true);
        assertFalse(verifDesconocido.valid());
        assertEquals(QrTrasladoService.MOTIVO_CLAVE_DESCONOCIDA, verifDesconocido.motivo());
    }

    @Test
    void rechazaEstadosNoValidosTrasladoDistintoYConductorReasignado() {
        Instant ahora = Instant.parse("2026-12-01T12:00:00Z");
        Traslado traslado = trasladoAsignado(42L, 7L, 10L, 5L);
        Traslado otroTraslado = trasladoAsignado(99L, 7L, 10L, 5L);
        TrasladoService trasladoService = mock(TrasladoService.class);
        when(trasladoService.buscar(42L)).thenReturn(Optional.of(traslado));
        when(trasladoService.buscar(99L)).thenReturn(Optional.of(otroTraslado));
        when(trasladoService.estadoActual(otroTraslado)).thenReturn("ASIGNADO");

        KeyPair kp = QrSigningKeyManager.generateEphemeralP256KeyPair();
        QrTrasladoService service = new QrTrasladoService(
                trasladoService, new QrSigningKeyManager("belmonte-qr-v1", kp, Map.of()),
                objectMapper, "belmonte-viajes-service", "belmonte-qr-verifier", 900,
                Clock.fixed(ahora, ZoneOffset.UTC));

        // Emisión rechazada en PENDIENTE, FINALIZADO, CANCELADO
        for (String estadoInvalido : Set.of("PENDIENTE", "FINALIZADO", "CANCELADO")) {
            when(trasladoService.estadoActual(traslado)).thenReturn(estadoInvalido);
            ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                    () -> service.emitirQr(42L, 1L, true));
            assertEquals(409, ex.getStatusCode().value());
        }

        // Emitir en ASIGNADO
        when(trasladoService.estadoActual(traslado)).thenReturn("ASIGNADO");
        QrEmitidoResponse emitido = service.emitirQr(42L, 1L, true);

        // Verificar contra otro traslado -> TRASLADO_NO_COINCIDE
        QrVerificacionResponse otro = service.verificarQr(99L, emitido.qrToken(), 1L, true);
        assertFalse(otro.valid());
        assertEquals(QrTrasladoService.MOTIVO_TRASLADO_NO_COINCIDE, otro.motivo());

        // Verificar tras cancelar -> ESTADO_TRASLADO_INVALIDO
        when(trasladoService.estadoActual(traslado)).thenReturn("CANCELADO");
        QrVerificacionResponse cancelado = service.verificarQr(42L, emitido.qrToken(), 1L, true);
        assertFalse(cancelado.valid());
        assertEquals(QrTrasladoService.MOTIVO_ESTADO_TRASLADO_INVALIDO, cancelado.motivo());

        // Verificar tras reasignar conductor -> CONDUCTOR_NO_COINCIDE
        when(trasladoService.estadoActual(traslado)).thenReturn("ASIGNADO");
        traslado.asignar(20L, 5L);
        QrVerificacionResponse reasignado = service.verificarQr(42L, emitido.qrToken(), 1L, true);
        assertFalse(reasignado.valid());
        assertEquals(QrTrasladoService.MOTIVO_CONDUCTOR_NO_COINCIDE, reasignado.motivo());
    }

    private Traslado trasladoAsignado(Long id, Long solicitanteId, Long conductorId, Long vehiculoId) {
        Ubicacion origen = new Ubicacion(1L, "Origen", null, null);
        Ubicacion destino = new Ubicacion(2L, "Destino", null, null);
        Traslado traslado = new Traslado(
                solicitanteId,
                origen,
                destino,
                OffsetDateTime.parse("2026-12-01T14:00:00Z"),
                OffsetDateTime.parse("2026-12-01T15:00:00Z"),
                null,
                Set.of(101L));
        ReflectionTestUtils.setField(traslado, "id", id);
        if (conductorId != null && vehiculoId != null) {
            traslado.asignar(conductorId, vehiculoId);
        }
        return traslado;
    }
}
