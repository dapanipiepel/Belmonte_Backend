package com.belmonte.vehiculos_service.repository;

import java.util.List;
import java.util.Optional;

import com.belmonte.vehiculos_service.model.TipoVehiculo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TipoVehiculoRepository extends JpaRepository<TipoVehiculo, Long> {

    @Query("select t from TipoVehiculo t order by upper(t.descripcion) asc, t.id asc")
    List<TipoVehiculo> findAllOrdered();

    @Query("select t from TipoVehiculo t where upper(trim(t.codigo)) = upper(:codigo)")
    Optional<TipoVehiculo> findByCodigoNormalized(@Param("codigo") String codigo);

    @Query("select t from TipoVehiculo t where upper(trim(t.descripcion)) = upper(:descripcion)")
    Optional<TipoVehiculo> findByDescripcionNormalized(@Param("descripcion") String descripcion);
}
