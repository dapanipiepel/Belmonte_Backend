package com.belmonte.viajes_service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.belmonte.viajes_service.service.NotificacionPushEvento;
import com.belmonte.viajes_service.service.NotificacionPushOutboxTransactions;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = {
        "jwt.secret=test-push-outbox-jwt-secret-minimum-32-bytes",
        "internal.api.secret=test-push-outbox-internal-secret",
        "usuarios.service.uri=http://127.0.0.1:1",
        "vehiculos.service.uri=http://127.0.0.1:1",
        "notificaciones.push.max-intentos=3",
        "notificaciones.push.ttl-hours=24",
        "spring.datasource.url=jdbc:h2:mem:pushoutboxtest;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class NotificacionPushOutboxTest {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ApplicationEventPublisher events;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private NotificacionPushOutboxTransactions outbox;

    @BeforeEach
    void limpiar() {
        jdbc.update("DELETE FROM notificaciones_push_outbox");
    }

    @Test
    void storesEventsInTheBusinessTransactionAndReclaimsExpiredLeases() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                events.publishEvent(new NotificacionPushEvento(
                        List.of(41L), 123L, "ASIGNADO", "Asignado", "Origen a destino")));
        assertEquals(1, count());

        String id = outbox.buscarDisponibles().get(0);
        assertNotNull(jdbc.queryForObject(
                "SELECT expira_en FROM notificaciones_push_outbox WHERE event_id = ?",
                OffsetDateTime.class, id));

        var firstClaim = outbox.reclamar(id);
        assertEquals(1, firstClaim.intentos());
        assertEquals("PROCESANDO", state(id));

        jdbc.update("UPDATE notificaciones_push_outbox SET reclamo_hasta = DATEADD('SECOND', -1, CURRENT_TIMESTAMP) "
                + "WHERE event_id = ?", id);
        var recoveredClaim = outbox.reclamar(id);
        assertEquals(2, recoveredClaim.intentos());
        assertEquals(List.of(41L), recoveredClaim.evento().usuarioIds());

        outbox.marcarEnviada(id, recoveredClaim.reclamoId());
        assertEquals("ENVIADA", state(id));
        assertEquals(1, count());
    }

    @Test
    void persistsPartialPendingTokensAndMovesToDlqAfterMaxAttempts() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                events.publishEvent(new NotificacionPushEvento(
                        List.of(41L), 200L, "ASIGNADO", "Asignado", "Detalle")));
        String id = outbox.buscarDisponibles().get(0);

        var claim1 = outbox.reclamar(id);
        assertEquals(1, claim1.intentos());
        outbox.programarReintento(id, claim1.reclamoId(), claim1.intentos(),
                "UNAVAILABLE", List.of("token-reintento"));
        assertEquals("PENDIENTE", state(id));

        jdbc.update("UPDATE notificaciones_push_outbox SET disponible_en = DATEADD('SECOND', -1, CURRENT_TIMESTAMP) "
                + "WHERE event_id = ?", id);
        var claim2 = outbox.reclamar(id);
        assertEquals(2, claim2.intentos());
        assertEquals(List.of("token-reintento"), claim2.tokensPendientes());
        outbox.programarReintento(id, claim2.reclamoId(), claim2.intentos(),
                "UNAVAILABLE", List.of("token-reintento"));

        jdbc.update("UPDATE notificaciones_push_outbox SET disponible_en = DATEADD('SECOND', -1, CURRENT_TIMESTAMP) "
                + "WHERE event_id = ?", id);
        var claim3 = outbox.reclamar(id);
        assertEquals(3, claim3.intentos());
        outbox.programarReintento(id, claim3.reclamoId(), claim3.intentos(),
                "UNAVAILABLE", List.of("token-reintento"));

        assertEquals("FALLIDA", state(id));
        assertNotNull(jdbc.queryForObject(
                "SELECT fallido_en FROM notificaciones_push_outbox WHERE event_id = ?",
                OffsetDateTime.class, id));
        assertTrue(outbox.buscarDisponibles().isEmpty());
    }

    @Test
    void movesMalformedJsonPoisonPillDirectlyToDlqWithoutLooping() {
        String id = UUID.randomUUID().toString();
        OffsetDateTime ahora = OffsetDateTime.now(ZoneOffset.UTC);
        jdbc.update("""
                INSERT INTO notificaciones_push_outbox
                (event_id, traslado_id, usuario_ids_json, estado_traslado, titulo, cuerpo,
                 estado, intentos, disponible_en, creado_en, expira_en)
                VALUES (?, 300, '{malformed-json', 'ASIGNADO', 'Titulo', 'Cuerpo',
                        'PENDIENTE', 0, ?, ?, ?)
                """, id, ahora.minusSeconds(5), ahora.minusSeconds(5), ahora.plusHours(24));

        assertNull(outbox.reclamar(id));
        assertEquals("FALLIDA", state(id));
        assertTrue(outbox.buscarDisponibles().isEmpty());
    }

    @Test
    void expiresEventsPastTtlIntoDlq() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                events.publishEvent(new NotificacionPushEvento(
                        List.of(41L), 400L, "ASIGNADO", "Antiguo", "Vencido")));
        String id = outbox.buscarDisponibles().get(0);
        jdbc.update("UPDATE notificaciones_push_outbox SET expira_en = DATEADD('SECOND', -5, CURRENT_TIMESTAMP) "
                + "WHERE event_id = ?", id);

        assertEquals(1, outbox.expirarVencidas());
        assertEquals("FALLIDA", state(id));
        assertTrue(outbox.buscarDisponibles().isEmpty());
    }

    private int count() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notificaciones_push_outbox", Integer.class);
    }

    private String state(String id) {
        return jdbc.queryForObject("SELECT estado FROM notificaciones_push_outbox WHERE event_id = ?",
                String.class, id);
    }
}
