package com.belmonte.usuarios_service.repository;

import com.belmonte.usuarios_service.model.Empresa;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface EmpresaRepository extends JpaRepository<Empresa, Long>, JpaSpecificationExecutor<Empresa> {
    List<Empresa> findAllByOrderByRazonSocialAscIdEmpresaAsc();
    List<Empresa> findAllByActivaOrderByRazonSocialAscIdEmpresaAsc(Integer activa);
}
