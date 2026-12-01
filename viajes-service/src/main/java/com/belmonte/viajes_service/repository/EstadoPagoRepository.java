package com.belmonte.viajes_service.repository;

import com.belmonte.viajes_service.model.EstadoPago;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EstadoPagoRepository extends JpaRepository<EstadoPago, Long> {
    Optional<EstadoPago> findByCodigo(String codigo);
}
