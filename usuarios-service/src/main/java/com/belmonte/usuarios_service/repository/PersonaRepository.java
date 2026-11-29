
package com.belmonte.usuarios_service.repository;

import com.belmonte.usuarios_service.model.Persona;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PersonaRepository extends JpaRepository<Persona, Long>, JpaSpecificationExecutor<Persona> {

    boolean existsByEmail(String email);

    Optional<Persona> findByEmailIgnoreCase(String email);

    Optional<Persona> findByPaisDocumento_IdPaisAndTipoDocumento_IdTipoDocumentoAndRutDni(
            Long idPais, Long idTipoDocumento, String rutDni);

    @EntityGraph(attributePaths = {"paisDocumento", "tipoDocumento"})
    List<Persona> findAllByOrderByNombreCompletoAscIdPersonaAsc();

    @Override
    @EntityGraph(attributePaths = {"paisDocumento", "tipoDocumento"})
    List<Persona> findAll(Specification<Persona> spec, Sort sort);

    @Override
    @EntityGraph(attributePaths = {"paisDocumento", "tipoDocumento"})
    Page<Persona> findAll(Specification<Persona> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"paisDocumento", "tipoDocumento"})
    Page<Persona> findAll(Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"paisDocumento", "tipoDocumento"})
    Optional<Persona> findById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Persona p where p.idPersona = :id")
    Optional<Persona> findForUpdate(@Param("id") Long id);
}
