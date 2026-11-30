package com.belmonte.viajes_service.service;

import com.belmonte.viajes_service.model.NotificacionPushOutbox;
import com.belmonte.viajes_service.repository.NotificacionPushOutboxRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Service
public class NotificacionPushOutboxTransactions {
    private static final Logger log = LoggerFactory.getLogger(NotificacionPushOutboxTransactions.class);
    private static final int BATCH_SIZE = 50;
    public static final int DEFAULT_MAX_INTENTOS = 10;
    public static final long DEFAULT_TTL_HOURS = 24L;

    private final NotificacionPushOutboxRepository outbox;
    private final ObjectMapper json;
    private final int maxIntentos;
    private final long ttlHours;

    @Autowired
    public NotificacionPushOutboxTransactions(
            NotificacionPushOutboxRepository outbox,
            ObjectMapper json,
            @Value("${notificaciones.push.max-intentos:10}") int maxIntentos,
            @Value("${notificaciones.push.ttl-hours:24}") long ttlHours) {
        if (maxIntentos <= 0) {
            throw new IllegalStateException("notificaciones.push.max-intentos debe ser mayor a cero");
        }
        if (ttlHours <= 0) {
            throw new IllegalStateException("notificaciones.push.ttl-hours debe ser mayor a cero");
        }
        this.outbox = outbox;
        this.json = json;
        this.maxIntentos = maxIntentos;
        this.ttlHours = ttlHours;
    }

    public NotificacionPushOutboxTransactions(NotificacionPushOutboxRepository outbox, ObjectMapper json) {
        this(outbox, json, DEFAULT_MAX_INTENTOS, DEFAULT_TTL_HOURS);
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
        notificacion.setExpiraEn(ahora.plusHours(ttlHours));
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
        if (notificacion.getExpiraEn() != null && !notificacion.getExpiraEn().isAfter(ahora)) {
            outbox.marcarFallida(eventId, reclamoId, ahora, "TTL expirado");
            log.warn("Notificacion push {} movida a DLQ (FALLIDA) por TTL expirado", eventId);
            return null;
        }
        if (notificacion.getIntentos() > maxIntentos) {
            outbox.marcarFallida(eventId, reclamoId, ahora, "Limite de reintentos excedido");
            log.warn("Notificacion push {} movida a DLQ (FALLIDA) por superar maxIntentos={}", eventId, maxIntentos);
            return null;
        }
        List<Long> usuarioIds;
        List<String> tokensPendientes;
        try {
            Long[] ids = json.readValue(notificacion.getUsuarioIdsJson(), Long[].class);
            if (ids == null) {
                throw new IllegalArgumentException("usuario_ids_json nulo");
            }
            usuarioIds = List.of(ids);
            if (notificacion.getTokensPendientesJson() != null && !notificacion.getTokensPendientesJson().isBlank()) {
                String[] pendientes = json.readValue(notificacion.getTokensPendientesJson(), String[].class);
                tokensPendientes = pendientes == null ? List.of() : List.of(pendientes);
            } else {
                tokensPendientes = List.of();
            }
        } catch (JacksonException | IllegalArgumentException exception) {
            outbox.marcarFallida(eventId, reclamoId, ahora, truncar("JSON malformado: " + exception.getClass().getSimpleName()));
            log.error("Notificacion push {} movida a DLQ (FALLIDA) por JSON malformado", eventId);
            return null;
        }
        return new Reclamo(eventId, reclamoId, notificacion.getIntentos(),
                new NotificacionPushEvento(usuarioIds, notificacion.getTrasladoId(),
                        notificacion.getEstadoTraslado(), notificacion.getTitulo(), notificacion.getCuerpo()),
                tokensPendientes);
    }

    @Transactional
    public void marcarEnviada(String eventId, String reclamoId) {
        outbox.marcarEnviada(eventId, reclamoId, ahora());
    }

    @Transactional
    public void marcarFallida(String eventId, String reclamoId, String causa) {
        outbox.marcarFallida(eventId, reclamoId, ahora(), truncar(causa));
    }

    @Transactional
    public void programarReintento(String eventId, String reclamoId, int intentos, String causa) {
        programarReintento(eventId, reclamoId, intentos, causa, null);
    }

    @Transactional
    public void programarReintento(String eventId, String reclamoId, int intentos, String causa,
                                   List<String> tokensPendientes) {
        OffsetDateTime ahora = ahora();
        String error = truncar(causa);
        NotificacionPushOutbox actual = outbox.findById(eventId).orElse(null);
        boolean ttlVencido = actual != null && actual.getExpiraEn() != null
                && !actual.getExpiraEn().isAfter(ahora);
        if (intentos >= maxIntentos || ttlVencido) {
            String motivoDlq = ttlVencido ? "TTL expirado" : error;
            outbox.marcarFallida(eventId, reclamoId, ahora, motivoDlq);
            log.warn("Notificacion push {} movida a DLQ (FALLIDA) tras {} intentos: {}", eventId, intentos, motivoDlq);
            return;
        }
        long segundos = Math.min(3600, 5L << Math.min(Math.max(intentos - 1, 0), 9));
        String pendientesJson = (tokensPendientes == null || tokensPendientes.isEmpty())
                ? null
                : json.writeValueAsString(tokensPendientes);
        outbox.reintentar(eventId, reclamoId, ahora.plusSeconds(segundos), error, pendientesJson);
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 60000)
    @Transactional
    public int expirarVencidas() {
        return outbox.expirarVencidas(ahora());
    }

    public int maxIntentos() {
        return maxIntentos;
    }

    private String truncar(String causa) {
        String valor = (causa == null || causa.isBlank()) ? "Error desconocido" : causa.trim();
        return valor.length() <= 100 ? valor : valor.substring(0, 100);
    }

    private OffsetDateTime ahora() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }

    public record Reclamo(String eventId, String reclamoId, int intentos,
                          NotificacionPushEvento evento, List<String> tokensPendientes) {
        public Reclamo(String eventId, String reclamoId, int intentos, NotificacionPushEvento evento) {
            this(eventId, reclamoId, intentos, evento, List.of());
        }
    }
}
