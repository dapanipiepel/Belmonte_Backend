package com.belmonte.vehiculos_service.service;

import com.belmonte.vehiculos_service.dto.VehiculoRequest;
import com.belmonte.vehiculos_service.model.ModeloVehiculo;
import com.belmonte.vehiculos_service.model.TipoVehiculo;
import com.belmonte.vehiculos_service.model.Vehiculo;
import com.belmonte.vehiculos_service.repository.VehiculoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class VehiculoService {

    private final VehiculoRepository vehiculoRepository;
    private final CatalogoVehiculosService catalogoService;

    public VehiculoService(VehiculoRepository vehiculoRepository,
                           CatalogoVehiculosService catalogoService) {
        this.vehiculoRepository = vehiculoRepository;
        this.catalogoService = catalogoService;
    }

    public List<Vehiculo> obtenerTodos() {
        return vehiculoRepository.findAll();
    }

    public List<Vehiculo> obtenerDisponibles() {
        return vehiculoRepository.findByActivoTrue();
    }

    public Optional<Vehiculo> buscarPorId(Long id) {
        return vehiculoRepository.findById(id);
    }

    @Transactional
    public Vehiculo guardar(VehiculoRequest request) {
        TipoVehiculo tipo = catalogoService.resolverTipoParaVehiculo(
                request.tipoId(), request.tipoCodigo(), request.tipo());
        ModeloVehiculo modelo = catalogoService.resolverModeloParaVehiculo(
                request.modeloId(), request.marcaId(), request.marca(), request.modelo());

        String patenteNormalizada = request.patente().trim().toUpperCase(Locale.ROOT);
        String colorNormalizado = CatalogoVehiculosService.normalizarTexto(request.color());

        return vehiculoRepository.saveAndFlush(new Vehiculo(
                tipo,
                modelo,
                patenteNormalizada,
                request.anio(),
                colorNormalizado,
                request.capacidadPasajeros(),
                request.activo() == null || request.activo()));
    }

}
