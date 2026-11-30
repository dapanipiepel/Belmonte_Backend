package com.belmonte.viajes_service.service;

import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.Notification;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import org.springframework.scheduling.annotation.Scheduled;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class NotificacionPushService {
    private static final Logger log = LoggerFactory.getLogger(NotificacionPushService.class);
    private static final int MAX_TOKENS_PER_MESSAGE = 500;

    private final Optional<FirebaseMessaging> firebaseMessaging;
    private final DispositivosUsuariosClient dispositivos;
    private final NotificacionPushOutboxTransactions outbox;

    public NotificacionPushService(
            Optional<FirebaseMessaging> firebaseMessaging,
            DispositivosUsuariosClient dispositivos,
            NotificacionPushOutboxTransactions outbox) {
        this.firebaseMessaging = firebaseMessaging;
        this.dispositivos = dispositivos;
        this.outbox = outbox;
        if (firebaseMessaging.isEmpty()) {
            log.info("FCM deshabilitado; los eventos push quedan persistidos en outbox para reanudarse al configurar credenciales");
        }
    }

    @Scheduled(fixedDelay = 2000, initialDelay = 2000)
    public void procesarPendientes() {
        FirebaseMessaging messaging = firebaseMessaging.orElse(null);
        if (messaging == null) {
            return;
        }

        for (String eventId : outbox.buscarDisponibles()) {
            NotificacionPushOutboxTransactions.Reclamo reclamo = null;
            try {
                reclamo = outbox.reclamar(eventId);
                if (reclamo == null) {
                    continue;
                }
                enviar(reclamo.evento(), messaging);
                outbox.marcarEnviada(reclamo.eventId(), reclamo.reclamoId());
            } catch (RuntimeException exception) {
                if (reclamo != null) {
                    try {
                        outbox.programarReintento(reclamo.eventId(), reclamo.reclamoId(),
                                reclamo.intentos(), exception.getClass().getSimpleName());
                    } catch (RuntimeException persistenciaException) {
                        log.error("No se pudo reprogramar la notificacion {}: {}",
                                reclamo.eventId(), persistenciaException.getClass().getSimpleName());
                    }
                    log.warn("Falló el envío de notificacion {}; se reintentara: {}",
                            reclamo.eventId(), exception.getClass().getSimpleName());
                } else {
                    log.warn("No se pudo reclamar la notificacion {}: {}",
                            eventId, exception.getClass().getSimpleName());
                }
            }
        }
    }

    private void enviar(NotificacionPushEvento evento, FirebaseMessaging messaging) {
        LinkedHashSet<String> tokens = new LinkedHashSet<>();
        for (Long usuarioId : evento.usuarioIds()) {
            tokens.addAll(dispositivos.tokensActivos(usuarioId));
        }
        if (tokens.isEmpty()) {
            return;
        }

        List<String> todosLosTokens = new ArrayList<>(tokens);
        for (int inicio = 0; inicio < todosLosTokens.size(); inicio += MAX_TOKENS_PER_MESSAGE) {
            int fin = Math.min(inicio + MAX_TOKENS_PER_MESSAGE, todosLosTokens.size());
            MulticastMessage mensaje = MulticastMessage.builder()
                    .addAllTokens(todosLosTokens.subList(inicio, fin))
                    .setNotification(Notification.builder()
                            .setTitle(evento.titulo())
                            .setBody(evento.cuerpo())
                            .build())
                    .putData("trasladoId", evento.trasladoId().toString())
                    .putData("estado", evento.estado())
                    .build();
            try {
                BatchResponse respuesta = messaging.sendEachForMulticast(mensaje);
                if (respuesta.getFailureCount() > 0) {
                    throw new IllegalStateException("FCM rechazo uno o mas tokens");
                }
            } catch (FirebaseMessagingException | RuntimeException exception) {
                throw new IllegalStateException("Fallo de envio FCM", exception);
            }
        }
    }
}
