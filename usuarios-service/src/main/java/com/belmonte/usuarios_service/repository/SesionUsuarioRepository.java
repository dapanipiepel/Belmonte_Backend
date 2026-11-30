package com.belmonte.usuarios_service.repository;

import com.belmonte.usuarios_service.model.SesionUsuario;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SesionUsuarioRepository extends JpaRepository<SesionUsuario, String> {

    @Query("SELECT s.usuario.idUsuario AS usuarioId, s.fechaExpiracionInstante AS fechaExpiracionInstante "
            + "FROM SesionUsuario s WHERE s.sesionId = :sesionId AND s.activa = 1")
    Optional<SesionActiva> findActivaResumen(@Param("sesionId") String sesionId);

    Optional<SesionUsuario> findBySesionIdAndUsuario_IdUsuario(String sesionId, Long usuarioId);

    @Query("""
            select nueva.usuario.idUsuario as usuarioId
            from SesionUsuario anterior, SesionUsuario nueva
            where anterior.sesionId = :sesionId
              and anterior.renovadaASesionId = nueva.sesionId
              and anterior.usuario.idUsuario = nueva.usuario.idUsuario
              and anterior.fechaRevocacion is not null
              and anterior.fechaRevocacion >= :limiteVentana
              and nueva.activa = 1
              and nueva.fechaExpiracionInstante > :ahora
            """)
    Optional<SesionRenovada> findSesionRenovadaActiva(
            @Param("sesionId") String sesionId,
            @Param("ahora") OffsetDateTime ahora,
            @Param("limiteVentana") OffsetDateTime limiteVentana);

    @Query("""
            select anterior.usuario.idUsuario
            from SesionUsuario anterior
            where anterior.sesionId = :sesionId
              and anterior.renovadaASesionId is not null
            """)
    Optional<Long> findUsuarioIdDeSesionRotada(@Param("sesionId") String sesionId);

    @Query("select s.usuario.idUsuario from SesionUsuario s where s.sesionId = :sesionId")
    Optional<Long> findUsuarioIdBySesionId(@Param("sesionId") String sesionId);

    @Query("SELECT s.sesionId AS sesionId, s.fechaInicio AS fechaInicio, "
            + "s.fechaExpiracionInstante AS fechaExpiracionInstante "
            + "FROM SesionUsuario s WHERE s.usuario.idUsuario = :usuarioId AND s.activa = 1 "
            + "AND s.fechaExpiracionInstante > :ahora ORDER BY s.fechaInicio DESC, s.sesionId ASC")
    List<SesionVigente> findResumenVigentesByUsuarioId(@Param("usuarioId") Long usuarioId,
                                                       @Param("ahora") OffsetDateTime ahora);

    @Modifying
    @Query("UPDATE SesionUsuario s SET s.activa = 0, s.fechaRevocacion = :fechaRevocacion "
            + "WHERE s.sesionId = :sesionId AND s.usuario.idUsuario = :usuarioId AND s.activa = 1")
    int revokeActiveBySesionIdAndUsuarioId(@Param("sesionId") String sesionId, @Param("usuarioId") Long usuarioId,
                                           @Param("fechaRevocacion") OffsetDateTime fechaRevocacion);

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

    interface SesionActiva {
        Long getUsuarioId();
        OffsetDateTime getFechaExpiracionInstante();

        default boolean vigenteEn(Instant ahora) {
            OffsetDateTime exp = getFechaExpiracionInstante();
            return exp != null && exp.toInstant().isAfter(ahora);
        }
    }

    interface SesionRenovada {
        Long getUsuarioId();
    }

    interface SesionVigente {
        String getSesionId();
        LocalDateTime getFechaInicio();
        OffsetDateTime getFechaExpiracionInstante();
    }
}
