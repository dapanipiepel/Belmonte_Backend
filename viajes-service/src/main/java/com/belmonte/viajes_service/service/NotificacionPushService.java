package com.belmonte.viajes_service.service;

import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.Notification;
import com.google.firebase.messaging.SendResponse;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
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
                ResultadoEnvio resultado = enviar(reclamo, messaging);
                if (!resultado.tokensPermanentes().isEmpty()) {
                    try {
                        dispositivos.desactivarTokens(resultado.tokensPermanentes());
                    } catch (RuntimeException pruneException) {
                        log.warn("No se pudieron desactivar {} tokens FCM invalidos para {}: {}",
                                resultado.tokensPermanentes().size(), reclamo.eventId(),
                                pruneException.getClass().getSimpleName());
                    }
                }
                if (!resultado.tokensTransitorios().isEmpty()) {
                    outbox.programarReintento(
                            reclamo.eventId(),
                            reclamo.reclamoId(),
                            reclamo.intentos(),
                            resultado.ultimoError(),
                            resultado.tokensTransitorios());
                    log.warn("Envio parcial/fallido para notificacion {} ({} exitosos, {} invalidos, {} para reintento)",
                            reclamo.eventId(), resultado.exitosos(),
                            resultado.tokensPermanentes().size(), resultado.tokensTransitorios().size());
                } else if (resultado.exitosos() == 0 && !resultado.tokensPermanentes().isEmpty()) {
                    outbox.marcarFallida(reclamo.eventId(), reclamo.reclamoId(),
                            "Tokens FCM invalidos o no registrados");
                } else {
                    outbox.marcarEnviada(reclamo.eventId(), reclamo.reclamoId());
                }
            } catch (RuntimeException exception) {
                if (reclamo != null) {
                    try {
                        outbox.programarReintento(reclamo.eventId(), reclamo.reclamoId(),
                                reclamo.intentos(), exception.getClass().getSimpleName());
                    } catch (RuntimeException persistenciaException) {
                        log.error("No se pudo reprogramar la notificacion {}: {}",
                                reclamo.eventId(), persistenciaException.getClass().getSimpleName());
                    }
                    log.warn("Fallo el envio de notificacion {}; se reintentara: {}",
                            reclamo.eventId(), exception.getClass().getSimpleName());
                } else {
                    log.warn("No se pudo reclamar la notificacion {}: {}",
                            eventId, exception.getClass().getSimpleName());
                }
            }
        }
    }

    private ResultadoEnvio enviar(NotificacionPushOutboxTransactions.Reclamo reclamo, FirebaseMessaging messaging) {
        NotificacionPushEvento evento = reclamo.evento();
        List<String> todosLosTokens = resolverTokensObjetivo(reclamo);
        if (todosLosTokens.isEmpty()) {
            return new ResultadoEnvio(0, List.of(), List.of(), null);
        }

        int exitosos = 0;
        List<String> permanentes = new ArrayList<>();
        List<String> transitorios = new ArrayList<>();
        String ultimoError = null;

        for (int inicio = 0; inicio < todosLosTokens.size(); inicio += MAX_TOKENS_PER_MESSAGE) {
            int fin = Math.min(inicio + MAX_TOKENS_PER_MESSAGE, todosLosTokens.size());
            List<String> lote = todosLosTokens.subList(inicio, fin);
            MulticastMessage mensaje = MulticastMessage.builder()
                    .addAllTokens(lote)
                    .setNotification(Notification.builder()
                            .setTitle(evento.titulo())
                            .setBody(evento.cuerpo())
                            .build())
                    .putData("trasladoId", evento.trasladoId().toString())
                    .putData("estado", evento.estado())
                    .build();
            try {
                BatchResponse respuesta = messaging.sendEachForMulticast(mensaje);
                List<SendResponse> respuestas = respuesta != null ? respuesta.getResponses() : null;
                if (respuestas != null && !respuestas.isEmpty()) {
                    int limite = Math.min(lote.size(), respuestas.size());
                    for (int i = 0; i < limite; i++) {
                        SendResponse item = respuestas.get(i);
                        if (item != null && item.isSuccessful()) {
                            exitosos++;
                        } else {
                            FirebaseMessagingException fcmEx = item != null ? item.getException() : null;
                            if (esErrorPermanenteDeToken(fcmEx)) {
                                permanentes.add(lote.get(i));
                            } else {
                                transitorios.add(lote.get(i));
                                ultimoError = extraerCausa(fcmEx);
                            }
                        }
                    }
                    for (int i = limite; i < lote.size(); i++) {
                        transitorios.add(lote.get(i));
                        ultimoError = "FCM_INCOMPLETE_BATCH";
                    }
                } else if (respuesta != null && respuesta.getFailureCount() > 0) {
                    transitorios.addAll(lote);
                    ultimoError = "FCM_BATCH_FAILURE";
                } else {
                    exitosos += lote.size();
                }
            } catch (FirebaseMessagingException | RuntimeException exception) {
                transitorios.addAll(todosLosTokens.subList(inicio, todosLosTokens.size()));
                ultimoError = exception.getClass().getSimpleName();
                break;
            }
        }

        return new ResultadoEnvio(exitosos, List.copyOf(permanentes), List.copyOf(transitorios), ultimoError);
    }

    private List<String> resolverTokensObjetivo(NotificacionPushOutboxTransactions.Reclamo reclamo) {
        if (reclamo.tokensPendientes() != null && !reclamo.tokensPendientes().isEmpty()) {
            return new ArrayList<>(new LinkedHashSet<>(reclamo.tokensPendientes()));
        }
        LinkedHashSet<String> tokens = new LinkedHashSet<>();
        for (Long usuarioId : reclamo.evento().usuarioIds()) {
            tokens.addAll(dispositivos.tokensActivos(usuarioId));
        }
        return new ArrayList<>(tokens);
    }

    private boolean esErrorPermanenteDeToken(FirebaseMessagingException exception) {
        if (exception == null) {
            return false;
        }
        MessagingErrorCode code = exception.getMessagingErrorCode();
        return code == MessagingErrorCode.UNREGISTERED
                || code == MessagingErrorCode.INVALID_ARGUMENT
                || code == MessagingErrorCode.SENDER_ID_MISMATCH;
    }

    private String extraerCausa(FirebaseMessagingException exception) {
        if (exception == null) {
            return "FCM_ERROR";
        }
        if (exception.getMessagingErrorCode() != null) {
            return exception.getMessagingErrorCode().name();
        }
        return exception.getClass().getSimpleName();
    }

    private record ResultadoEnvio(
            int exitosos,
            List<String> tokensPermanentes,
            List<String> tokensTransitorios,
            String ultimoError) {}
}
