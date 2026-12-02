
package com.belmonte.usuarios_service.repository;

import com.belmonte.usuarios_service.dto.ConductorResumenResponse;
import com.belmonte.usuarios_service.model.Usuario;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

    @Override
    @EntityGraph(attributePaths = {"persona", "persona.paisDocumento", "persona.tipoDocumento", "rol", "empresa"})
    List<Usuario> findAll();

    boolean existsByPersona_Email(String email);
    boolean existsByPersona_IdPersona(Long idPersona);

    @Query("""
            select new com.belmonte.usuarios_service.dto.ConductorResumenResponse(u.idUsuario, p.nombreCompleto)
            from Usuario u
            join u.persona p
            join u.rol r
            where r.nombreRol = 'CONDUCTOR' and u.activo = 1
            order by p.nombreCompleto, u.idUsuario
            """)
    List<ConductorResumenResponse> findConductoresActivos();

    @Query("select u.persona.idPersona from Usuario u where u.persona.idPersona in :personaIds")
    Set<Long> findPersonaIdsConUsuario(@Param("personaIds") Collection<Long> personaIds);

    @Query("select u.idUsuario from Usuario u where lower(u.persona.email) = lower(:email)")
    Optional<Long> findIdByEmail(@Param("email") String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from Usuario u where u.idUsuario = :id")
    Optional<Usuario> findForUpdate(@Param("id") Long id);
}
