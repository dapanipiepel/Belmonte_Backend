package com.belmonte.viajes_service.service;

import com.belmonte.viajes_service.model.NotificacionPushOutbox;
import com.belmonte.viajes_service.repository.NotificacionPushOutboxRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class NotificacionPushOutboxTransactions {
    private static final int BATCH_SIZE = 50;
    private final NotificacionPushOutboxRepository outbox;
    private final ObjectMapper json;

    public NotificacionPushOutboxTransactions(NotificacionPushOutboxRepository outbox, ObjectMapper json) {
        this.outbox = outbox;
        this.json = json;
    }

    @Transactional
    public void registrar(NotificacionPushEvento evento) {
        OffsetDateTime ahora = ahora();
        NotificacionPushOutbox notificacion = new NotificacionPushOutbox();
        notificacion.setEventId(UUID.randomUUID().toString());
        notificacion.setTrasladoId(evento.trasladoId());
        notificacion.setUsuarioIdsJson(json.writeValueAsString(evento.usuarioIds()));
        notificacion.setEstadoTraslado(evento.estado());
        notificacion.setTitulo(evento.titulo());
        notificacion.setCuerpo(evento.cuerpo());
        notificacion.setEstado("PENDIENTE");
        notificacion.setIntentos(0);
        notificacion.setDisponibleEn(ahora);
        notificacion.setCreadoEn(ahora);
        outbox.save(notificacion);
    }

    @Transactional(readOnly = true)
    public List<String> buscarDisponibles() {
        return outbox.buscarDisponibles(ahora(), PageRequest.of(0, BATCH_SIZE));
    }

    @Transactional
    public Reclamo reclamar(String eventId) {
        OffsetDateTime ahora = ahora();
        String reclamoId = UUID.randomUUID().toString();
        int actualizadas = outbox.reclamar(eventId, reclamoId, ahora, ahora.plusMinutes(5));
        if (actualizadas == 0) {
            return null;
        }
        NotificacionPushOutbox notificacion = outbox.findById(eventId).orElseThrow();
        Long[] ids = json.readValue(notificacion.getUsuarioIdsJson(), Long[].class);
        List<Long> usuarioIds = List.of(ids);
        return new Reclamo(eventId, reclamoId, notificacion.getIntentos(),
                new NotificacionPushEvento(usuarioIds, notificacion.getTrasladoId(),
                        notificacion.getEstadoTraslado(), notificacion.getTitulo(), notificacion.getCuerpo()));
    }

    @Transactional
    public void marcarEnviada(String eventId, String reclamoId) {
        outbox.marcarEnviada(eventId, reclamoId, ahora());
    }

    @Transactional
    public void programarReintento(String eventId, String reclamoId, int intentos, String causa) {
        long segundos = Math.min(3600, 5L << Math.min(Math.max(intentos - 1, 0), 9));
        String error = causa.length() <= 100 ? causa : causa.substring(0, 100);
        outbox.reintentar(eventId, reclamoId, ahora().plusSeconds(segundos), error);
    }

    private OffsetDateTime ahora() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }

    public record Reclamo(String eventId, String reclamoId, int intentos, NotificacionPushEvento evento) {}
}
