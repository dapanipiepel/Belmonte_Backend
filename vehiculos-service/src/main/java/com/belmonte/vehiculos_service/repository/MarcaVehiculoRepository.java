package com.belmonte.vehiculos_service.repository;

import java.util.List;
import java.util.Optional;

import com.belmonte.vehiculos_service.model.MarcaVehiculo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MarcaVehiculoRepository extends JpaRepository<MarcaVehiculo, Long> {

    @Query("select m from MarcaVehiculo m order by upper(m.nombre) asc, m.id asc")
    List<MarcaVehiculo> findAllOrdered();

    @Query("select m from MarcaVehiculo m where upper(trim(m.nombre)) = upper(:nombre)")
    Optional<MarcaVehiculo> findByNombreNormalized(@Param("nombre") String nombre);
}
