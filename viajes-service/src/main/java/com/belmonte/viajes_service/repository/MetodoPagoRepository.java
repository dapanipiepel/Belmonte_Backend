package com.belmonte.viajes_service.repository;

import com.belmonte.viajes_service.model.MetodoPago;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MetodoPagoRepository extends JpaRepository<MetodoPago, Long> {
    Optional<MetodoPago> findByCodigo(String codigo);
}
