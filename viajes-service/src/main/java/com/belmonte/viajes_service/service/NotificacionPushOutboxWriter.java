package com.belmonte.viajes_service.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class NotificacionPushOutboxWriter {
    private final NotificacionPushOutboxTransactions outbox;

    public NotificacionPushOutboxWriter(NotificacionPushOutboxTransactions outbox) {
        this.outbox = outbox;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void registrar(NotificacionPushEvento evento) {
        outbox.registrar(evento);
    }
}
