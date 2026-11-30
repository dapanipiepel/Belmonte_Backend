package com.belmonte.usuarios_service.repository;

import com.belmonte.usuarios_service.model.DispositivoFcm;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DispositivoFcmRepository extends JpaRepository<DispositivoFcm, Long> {
    Optional<DispositivoFcm> findByToken(String token);

    Optional<DispositivoFcm> findByUsuarioIdAndToken(Long usuarioId, String token);

    @Query("select d.token from DispositivoFcm d where d.usuarioId = :usuarioId and d.activo = 1")
    List<String> findActiveTokensByUsuarioId(@Param("usuarioId") Long usuarioId);
}
