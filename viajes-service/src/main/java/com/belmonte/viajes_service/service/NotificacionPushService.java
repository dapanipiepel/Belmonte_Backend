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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Service
public class NotificacionPushService {
    private static final Logger log = LoggerFactory.getLogger(NotificacionPushService.class);
    private static final int MAX_TOKENS_PER_MESSAGE = 500;

    private final Optional<FirebaseMessaging> firebaseMessaging;
    private final DispositivosUsuariosClient dispositivos;

    public NotificacionPushService(
            Optional<FirebaseMessaging> firebaseMessaging,
            DispositivosUsuariosClient dispositivos) {
        this.firebaseMessaging = firebaseMessaging;
        this.dispositivos = dispositivos;
    }

    @Async("pushNotificationExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void enviar(NotificacionPushEvento evento) {
        FirebaseMessaging messaging = firebaseMessaging.orElse(null);
        if (messaging == null) {
            return;
        }

        LinkedHashSet<String> tokens = new LinkedHashSet<>();
        for (Long usuarioId : evento.usuarioIds()) {
            try {
                tokens.addAll(dispositivos.tokensActivos(usuarioId));
            } catch (RuntimeException exception) {
                log.warn("No se pudieron consultar dispositivos para usuario {}: {}",
                        usuarioId, exception.getClass().getSimpleName());
            }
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
                    log.warn("FCM rechazo {} de {} notificaciones para traslado {}",
                            respuesta.getFailureCount(), fin - inicio, evento.trasladoId());
                }
            } catch (FirebaseMessagingException | RuntimeException exception) {
                log.warn("No se pudieron enviar notificaciones FCM para traslado {}: {}",
                        evento.trasladoId(), exception.getClass().getSimpleName());
            }
        }
    }
}
