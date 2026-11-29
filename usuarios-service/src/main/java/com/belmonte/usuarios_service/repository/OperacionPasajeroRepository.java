package com.belmonte.usuarios_service.repository;

import com.belmonte.usuarios_service.model.OperacionPasajero;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OperacionPasajeroRepository extends JpaRepository<OperacionPasajero, String> {
    Optional<OperacionPasajero> findByClave(String clave);

    @Modifying
    @Query("""
            update OperacionPasajero o set o.estado = 'EXPIRADA', o.actorId = null,
            o.solicitudHash = null, o.respuestaCodigo = null,
            o.respuestaJson = null, o.expiraEn = null
            where o.estado = 'COMPLETADA' and o.expiraEn <= :ahora
            """)
    int expirar(@Param("ahora") OffsetDateTime ahora);
}
