package com.belmonte.viajes_service.repository;

import com.belmonte.viajes_service.model.Pago;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PagoRepository extends JpaRepository<Pago, Long> {
    boolean existsByTraslado_IdAndEstadoPago_Codigo(Long trasladoId, String codigoEstado);
    List<Pago> findByTraslado_IdOrderByFechaPagoDescIdDesc(Long trasladoId);
}
