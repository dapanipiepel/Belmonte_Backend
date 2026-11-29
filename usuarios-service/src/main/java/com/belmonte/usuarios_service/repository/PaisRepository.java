
package com.belmonte.usuarios_service.repository;

import com.belmonte.usuarios_service.model.Pais;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaisRepository extends JpaRepository<Pais, Long> {
    Optional<Pais> findByNombrePaisIgnoreCase(String nombrePais);
}
