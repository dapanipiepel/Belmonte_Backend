package com.belmonte.vehiculos_service.controller;

import java.util.List;

import com.belmonte.vehiculos_service.model.MarcaVehiculo;
import com.belmonte.vehiculos_service.model.ModeloVehiculo;
import com.belmonte.vehiculos_service.model.TipoVehiculo;
import com.belmonte.vehiculos_service.service.CatalogoVehiculosService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/vehiculos/catalogos")
@CrossOrigin(origins = "*")
public class CatalogoVehiculosController {
    private final CatalogoVehiculosService catalogos;

    public CatalogoVehiculosController(CatalogoVehiculosService catalogos) {
        this.catalogos = catalogos;
    }

    public record TipoRequest(@Size(max = 20) String codigo,
                              @NotBlank @Size(max = 100) String descripcion) {}
    public record TipoResponse(Long id, String codigo, String descripcion) {
        static TipoResponse from(TipoVehiculo tipo) {
            return new TipoResponse(tipo.getId(), tipo.getCodigo(), tipo.getDescripcion());
        }
    }
    public record MarcaRequest(@NotBlank @Size(max = 50) String nombre) {}
    public record MarcaResponse(Long id, String nombre) {
        static MarcaResponse from(MarcaVehiculo marca) {
            return new MarcaResponse(marca.getId(), marca.getNombre());
        }
    }
    public record ModeloRequest(@Positive Long marcaId,
                                @Size(max = 50) String marca,
                                @NotBlank @Size(max = 50) String nombre) {}
    public record ModeloResponse(Long id, Long marcaId, String nombre) {
        static ModeloResponse from(ModeloVehiculo modelo) {
            return new ModeloResponse(modelo.getId(), modelo.getMarca().getId(), modelo.getNombre());
        }
    }

    @GetMapping("/tipos")
    public List<TipoResponse> listarTipos() {
        return catalogos.listarTipos().stream().map(TipoResponse::from).toList();
    }

    @PostMapping("/tipos")
    public ResponseEntity<TipoResponse> crearTipo(@Valid @RequestBody TipoRequest request) {
        var resultado = catalogos.obtenerOCrearTipo(request.codigo(), request.descripcion());
        return ResponseEntity.status(resultado.creado() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(TipoResponse.from(resultado.entidad()));
    }

    @GetMapping("/marcas")
    public List<MarcaResponse> listarMarcas() {
        return catalogos.listarMarcas().stream().map(MarcaResponse::from).toList();
    }

    @PostMapping("/marcas")
    public ResponseEntity<MarcaResponse> crearMarca(@Valid @RequestBody MarcaRequest request) {
        var resultado = catalogos.obtenerOCrearMarca(request.nombre());
        return ResponseEntity.status(resultado.creado() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(MarcaResponse.from(resultado.entidad()));
    }

    @GetMapping("/modelos")
    public List<ModeloResponse> listarModelos(@RequestParam(required = false) Long marcaId) {
        return catalogos.listarModelos(marcaId).stream().map(ModeloResponse::from).toList();
    }

    @PostMapping("/modelos")
    public ResponseEntity<ModeloResponse> crearModelo(@Valid @RequestBody ModeloRequest request) {
        var resultado = catalogos.obtenerOCrearModelo(request.marcaId(), request.marca(), request.nombre());
        return ResponseEntity.status(resultado.creado() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(ModeloResponse.from(resultado.entidad()));
    }
}
