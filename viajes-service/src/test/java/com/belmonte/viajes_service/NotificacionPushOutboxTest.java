package com.belmonte.viajes_service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.belmonte.viajes_service.service.NotificacionPushEvento;
import com.belmonte.viajes_service.service.NotificacionPushOutboxTransactions;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = {
        "jwt.secret=test-push-outbox-jwt-secret",
        "internal.api.secret=test-push-outbox-internal-secret",
        "usuarios.service.uri=http://127.0.0.1:1",
        "vehiculos.service.uri=http://127.0.0.1:1",
        "spring.datasource.url=jdbc:h2:mem:pushoutboxtest;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class NotificacionPushOutboxTest {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ApplicationEventPublisher events;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private NotificacionPushOutboxTransactions outbox;

    @Test
    void storesEventsInTheBusinessTransactionAndReclaimsExpiredLeases() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                events.publishEvent(new NotificacionPushEvento(
                        List.of(41L), 123L, "ASIGNADO", "Asignado", "Origen a destino")));
        assertEquals(1, count());

        String id = outbox.buscarDisponibles().get(0);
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

    private int count() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notificaciones_push_outbox", Integer.class);
    }

    private String state(String id) {
        return jdbc.queryForObject("SELECT estado FROM notificaciones_push_outbox WHERE event_id = ?",
                String.class, id);
    }
}
