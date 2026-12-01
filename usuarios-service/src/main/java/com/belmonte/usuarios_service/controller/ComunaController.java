package com.belmonte.usuarios_service.controller;

import com.belmonte.usuarios_service.service.ComunaService;
import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/comunas")
@CrossOrigin(origins = "*")
public class ComunaController {
    private final ComunaService comunas;

    public ComunaController(ComunaService comunas) {
        this.comunas = comunas;
    }

    public record CrearComunaRequest(
            @JsonAlias({"nombre", "comuna"})
            @NotBlank @Size(max = 100) String nombreComuna,
            @Positive Long regionId,
            @JsonAlias({"region"})
            @Size(max = 100) String nombreRegion,
            @JsonAlias({"pais"})
            @Size(max = 100) String nombrePais) {}

    @GetMapping
    public List<ComunaService.Comuna> listar() {
        return comunas.listar();
    }

    @PostMapping
    public ResponseEntity<ComunaService.Comuna> crear(@Valid @RequestBody CrearComunaRequest request) {
        var resultado = comunas.obtenerOCrear(
                request.nombreComuna(), request.regionId(), request.nombreRegion(), request.nombrePais());
        return ResponseEntity.status(resultado.creada() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(resultado.comuna());
    }
}
