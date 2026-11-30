package com.belmonte.viajes_service.repository;

import com.belmonte.viajes_service.model.BarreraRecurso;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BarreraRecursoRepository extends JpaRepository<BarreraRecurso, String> {
    boolean existsByTipoRecursoAndRecursoIdAndEstado(String tipoRecurso, Long recursoId, String estado);

    boolean existsByTipoRecursoAndRecursoIdAndEstadoAndOperacionIdNot(
            String tipoRecurso, Long recursoId, String estado, String operacionId);

    @Query("""
            select count(b) > 0 from BarreraRecurso b
            where b.tipoRecurso = :tipoRecurso and b.recursoId = :recursoId
              and b.estado = 'ABIERTA'
              and (b.expiraEn is null or b.expiraEn > :ahora)
            """)
    boolean existsActiva(
            @Param("tipoRecurso") String tipoRecurso,
            @Param("recursoId") Long recursoId,
            @Param("ahora") OffsetDateTime ahora);

    @Query("""
            select count(b) > 0 from BarreraRecurso b
            where b.tipoRecurso = :tipoRecurso and b.recursoId = :recursoId
              and b.estado = 'ABIERTA' and b.operacionId <> :operacionId
              and (b.expiraEn is null or b.expiraEn > :ahora)
            """)
    boolean existsActivaExcluyendo(
            @Param("tipoRecurso") String tipoRecurso,
            @Param("recursoId") Long recursoId,
            @Param("operacionId") String operacionId,
            @Param("ahora") OffsetDateTime ahora);

    @Query("""
            select b from BarreraRecurso b
            where b.tipoRecurso = :tipoRecurso and b.recursoId = :recursoId
              and b.estado = 'ABIERTA' and b.expiraEn is not null and b.expiraEn <= :ahora
            """)
    List<BarreraRecurso> findExpiradasPorRecurso(
            @Param("tipoRecurso") String tipoRecurso,
            @Param("recursoId") Long recursoId,
            @Param("ahora") OffsetDateTime ahora);

    @Query("""
            select b.operacionId from BarreraRecurso b
            where b.estado = 'ABIERTA' and b.expiraEn is not null and b.expiraEn <= :ahora
            order by b.expiraEn, b.operacionId
            """)
    List<String> findIdsExpiradas(@Param("ahora") OffsetDateTime ahora, Pageable pageable);

    @Query(value = """
            SELECT * FROM barreras_recurso
            WHERE operacion_id IN (:ids)
              AND estado = 'ABIERTA'
              AND expira_en IS NOT NULL
              AND expira_en <= :ahora
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<BarreraRecurso> findExpiradasForUpdateSkipLocked(
            @Param("ids") List<String> ids,
            @Param("ahora") OffsetDateTime ahora);
}
