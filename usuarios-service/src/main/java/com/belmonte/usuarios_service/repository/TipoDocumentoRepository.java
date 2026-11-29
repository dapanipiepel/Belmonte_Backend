
package com.belmonte.usuarios_service.repository;

import com.belmonte.usuarios_service.model.TipoDocumento;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TipoDocumentoRepository extends JpaRepository<TipoDocumento, Long> {
    Optional<TipoDocumento> findByCodigoTipoIgnoreCase(String codigoTipo);
}
