package com.belmonte.viajes_service.repository;

import com.belmonte.viajes_service.model.NotificacionPushOutbox;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificacionPushOutboxRepository extends JpaRepository<NotificacionPushOutbox, String> {
    @Query("""
            select o.eventId from NotificacionPushOutbox o
            where (o.estado = 'PENDIENTE' and o.disponibleEn <= :ahora)
               or (o.estado = 'PROCESANDO' and o.reclamoHasta <= :ahora)
            order by o.creadoEn, o.eventId
            """)
    List<String> buscarDisponibles(@Param("ahora") OffsetDateTime ahora, Pageable pageable);

    @Modifying(clearAutomatically = true)
    @Query("""
            update NotificacionPushOutbox o
            set o.estado = 'PROCESANDO', o.reclamoHasta = :reclamoHasta,
                o.reclamoId = :reclamoId, o.intentos = o.intentos + 1
            where o.eventId = :eventId
              and ((o.estado = 'PENDIENTE' and o.disponibleEn <= :ahora)
                or (o.estado = 'PROCESANDO' and o.reclamoHasta <= :ahora))
            """)
    int reclamar(@Param("eventId") String eventId, @Param("reclamoId") String reclamoId,
                 @Param("ahora") OffsetDateTime ahora, @Param("reclamoHasta") OffsetDateTime reclamoHasta);

    @Modifying
    @Query("""
            update NotificacionPushOutbox o
            set o.estado = 'ENVIADA', o.enviadoEn = :ahora,
                o.reclamoHasta = null, o.reclamoId = null, o.ultimoError = null
            where o.eventId = :eventId and o.estado = 'PROCESANDO' and o.reclamoId = :reclamoId
            """)
    int marcarEnviada(@Param("eventId") String eventId, @Param("reclamoId") String reclamoId,
                      @Param("ahora") OffsetDateTime ahora);

    @Modifying
    @Query("""
            update NotificacionPushOutbox o
            set o.estado = 'PENDIENTE', o.disponibleEn = :disponibleEn,
                o.reclamoHasta = null, o.reclamoId = null, o.ultimoError = :ultimoError
            where o.eventId = :eventId and o.estado = 'PROCESANDO' and o.reclamoId = :reclamoId
            """)
    int reintentar(@Param("eventId") String eventId, @Param("reclamoId") String reclamoId,
                   @Param("disponibleEn") OffsetDateTime disponibleEn, @Param("ultimoError") String ultimoError);
}
