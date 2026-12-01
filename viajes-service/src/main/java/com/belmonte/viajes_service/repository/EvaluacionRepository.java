package com.belmonte.viajes_service.repository;

import com.belmonte.viajes_service.model.Evaluacion;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EvaluacionRepository extends JpaRepository<Evaluacion, Long> {
    boolean existsByTraslado_Id(Long trasladoId);
    Optional<Evaluacion> findByTraslado_Id(Long trasladoId);

    @Query("""
            SELECT AVG(e.calificacion)
            FROM Evaluacion e
            WHERE e.traslado.conductorId = :conductorId
            """)
    Double promedioCalificacionPorConductor(@Param("conductorId") Long conductorId);

    @Query("""
            SELECT COUNT(e)
            FROM Evaluacion e
            WHERE e.traslado.conductorId = :conductorId
            """)
    long contarEvaluacionesPorConductor(@Param("conductorId") Long conductorId);
}
