package com.belmonte.usuarios_service.repository;

import com.belmonte.usuarios_service.model.SesionUsuario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface SesionUsuarioRepository extends JpaRepository<SesionUsuario, String> {
    Optional<SesionUsuario> findBySesionIdAndActiva(String sesionId, Integer activa);

    Optional<SesionUsuario> findBySesionIdAndUsuario_IdUsuario(String sesionId, Long usuarioId);

    @Query("select s.usuario.idUsuario from SesionUsuario s where s.sesionId = :sesionId")
    Optional<Long> findUsuarioIdBySesionId(@Param("sesionId") String sesionId);

    @Query("SELECT s FROM SesionUsuario s WHERE s.usuario.idUsuario = :usuarioId AND s.activa = 1 "
            + "AND s.fechaExpiracionInstante > :ahora ORDER BY s.fechaInicio DESC, s.sesionId ASC")
    List<SesionUsuario> findVigentesByUsuarioId(@Param("usuarioId") Long usuarioId, @Param("ahora") OffsetDateTime ahora);

    @Modifying
    @Query("UPDATE SesionUsuario s SET s.activa = 0 WHERE s.sesionId = :sesionId AND s.usuario.idUsuario = :usuarioId")
    int revokeBySesionIdAndUsuarioId(@Param("sesionId") String sesionId, @Param("usuarioId") Long usuarioId);

    @Modifying
    @Query("UPDATE SesionUsuario s SET s.activa = 0, s.fechaRevocacion = :fechaRevocacion "
            + "WHERE s.sesionId = :sesionId AND s.usuario.idUsuario = :usuarioId AND s.activa = 1")
    int revokeActiveBySesionIdAndUsuarioId(@Param("sesionId") String sesionId, @Param("usuarioId") Long usuarioId,
                                           @Param("fechaRevocacion") OffsetDateTime fechaRevocacion);

    @Modifying
    @Transactional
    @Query("UPDATE SesionUsuario s SET s.activa = 0 WHERE s.usuario.idUsuario = :usuarioId AND s.activa = 1")
    int revokeAllByUsuarioId(@Param("usuarioId") Long usuarioId);

    @Modifying
    @Query("UPDATE SesionUsuario s SET s.activa = 0, s.fechaRevocacion = :fechaRevocacion "
            + "WHERE s.usuario.idUsuario = :usuarioId AND s.activa = 1")
    int revokeAllByUsuarioIdWithTimestamp(@Param("usuarioId") Long usuarioId,
                                          @Param("fechaRevocacion") OffsetDateTime fechaRevocacion);

    @Modifying
    @Query("UPDATE SesionUsuario s SET s.activa = 0, s.fechaRevocacion = :fechaRevocacion "
            + "WHERE s.usuario.idUsuario = :usuarioId AND s.sesionId <> :sesionIdActual AND s.activa = 1")
    int revokeOthersByUsuarioId(@Param("usuarioId") Long usuarioId, @Param("sesionIdActual") String sesionIdActual,
                                @Param("fechaRevocacion") OffsetDateTime fechaRevocacion);
}
