package com.belmonte.usuarios_service.repository;

import com.belmonte.usuarios_service.model.Invitacion;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;

public interface InvitacionRepository extends JpaRepository<Invitacion, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Invitacion> findByTokenHash(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invitacion i where i.idInvitacion = :id")
    Optional<Invitacion> findForUpdate(@Param("id") Long id);

    @Query("select i.persona.idPersona from Invitacion i where i.tokenHash = :hash")
    Optional<Long> findPersonaIdByTokenHash(@Param("hash") String hash);

    @Query("select max(i.idInvitacion) from Invitacion i where i.persona.idPersona = :id")
    Optional<Long> findUltimaIdPorPersona(@Param("id") Long id);

    @Query("select max(i.idInvitacion) from Invitacion i where i.emailDestinatario = :email")
    Optional<Long> findUltimaIdPorEmail(@Param("email") String email);

    @EntityGraph(attributePaths = {"persona", "rol"})
    List<Invitacion> findAllByOrderByIdInvitacionDesc();

    @EntityGraph(attributePaths = {"persona", "rol"})
    List<Invitacion> findByPersona_IdPersonaOrderByIdInvitacionDesc(Long idPersona);

    @Modifying
    @Query("update Invitacion i set i.revocada = true, i.fechaRevocacion = :ahora "
            + "where i.persona.idPersona = :personaId and i.usada = false and i.revocada = false")
    int revocarPendientesPorPersona(@Param("personaId") Long personaId, @Param("ahora") OffsetDateTime ahora);
}