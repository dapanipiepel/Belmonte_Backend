package com.belmonte.vehiculos_service.repository;

import java.util.List;
import java.util.Optional;

import com.belmonte.vehiculos_service.model.ModeloVehiculo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ModeloVehiculoRepository extends JpaRepository<ModeloVehiculo, Long> {

    @Query("select mo from ModeloVehiculo mo join fetch mo.marca ma order by upper(ma.nombre) asc, upper(mo.nombre) asc, mo.id asc")
    List<ModeloVehiculo> findAllOrdered();

    @Query("select mo from ModeloVehiculo mo join fetch mo.marca ma where ma.id = :marcaId order by upper(mo.nombre) asc, mo.id asc")
    List<ModeloVehiculo> findByMarcaIdOrdered(@Param("marcaId") Long marcaId);

    @Query("select mo from ModeloVehiculo mo join fetch mo.marca ma where ma.id = :marcaId and upper(trim(mo.nombre)) = upper(:nombre)")
    Optional<ModeloVehiculo> findByMarcaIdAndNombreNormalized(@Param("marcaId") Long marcaId, @Param("nombre") String nombre);
}
