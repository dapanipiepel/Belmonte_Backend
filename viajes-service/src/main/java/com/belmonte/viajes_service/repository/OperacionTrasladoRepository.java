package com.belmonte.viajes_service.repository;

import com.belmonte.viajes_service.model.OperacionTraslado;
import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OperacionTrasladoRepository
        extends JpaRepository<OperacionTraslado, String> {
    Optional<OperacionTraslado> findByClave(String clave);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OperacionTraslado o where o.clave = :clave")
    Optional<OperacionTraslado> findForUpdate(@Param("clave") String clave);

    @Query("""
            select o.clave from OperacionTraslado o
            where o.estadoOperacion = 'PENDIENTE'
              and (o.creadoEn <= :limiteCreacion
                   or (o.jwtOriginalExpiraEn is not null and o.jwtOriginalExpiraEn <= :ahora))
            order by o.creadoEn, o.clave
            """)
    List<String> findClavesPendientesExpiradas(
            @Param("limiteCreacion") OffsetDateTime limiteCreacion,
            @Param("ahora") OffsetDateTime ahora,
            Pageable pageable);

    @Query(value = """
            SELECT * FROM operaciones_traslados
            WHERE clave IN (:claves)
              AND estado_operacion = 'PENDIENTE'
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OperacionTraslado> findPendientesForUpdateSkipLocked(@Param("claves") List<String> claves);

    @Modifying
    @Query("""
            update OperacionTraslado o set o.actorId = null, o.trasladoId = null,
            o.solicitudHash = null, o.respuestaJson = null, o.estadoOperacion = 'EXPIRADA',
            o.sesionOriginal = null, o.solicitudConductorId = null, o.solicitudVehiculoId = null,
            o.jwtOriginalExpiraEn = null
            where o.estadoOperacion = 'COMPLETADA' and o.expiraEn <= :ahora
            """)
    int expirarRespuestas(@Param("ahora") OffsetDateTime ahora);
}
