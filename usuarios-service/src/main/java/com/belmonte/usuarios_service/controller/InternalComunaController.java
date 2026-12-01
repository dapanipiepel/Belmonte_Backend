package com.belmonte.usuarios_service.controller;

import com.belmonte.usuarios_service.security.InternalApiAuthentication;
import com.belmonte.usuarios_service.service.ComunaService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class InternalComunaController {
    private final ComunaService comunas;
    private final InternalApiAuthentication authentication;

    public InternalComunaController(ComunaService comunas, InternalApiAuthentication authentication) {
        this.comunas = comunas;
        this.authentication = authentication;
    }

    public record ResolverComunaRequest(
            @Positive Long idComuna,
            @Size(max = 100) String nombreComuna,
            @Positive Long regionId,
            @Size(max = 100) String nombreRegion,
            @Size(max = 100) String nombrePais) {}

    @GetMapping("/internal/comunas/{id}")
    public ComunaService.Comuna consultar(
            @PathVariable Long id,
            @RequestHeader(value = "X-Belmonte-Internal-Secret", required = false) String secret) {
        authentication.requireValidSecret(secret);
        if (id <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Comuna invalida");
        }
        return comunas.buscar(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Comuna no encontrada"));
    }

    @PostMapping("/internal/comunas/resolver")
    public ComunaService.Comuna resolver(
            @Valid @RequestBody ResolverComunaRequest request,
            @RequestHeader(value = "X-Belmonte-Internal-Secret", required = false) String secret) {
        authentication.requireValidSecret(secret);
        if (request.idComuna() != null) {
            return comunas.buscar(request.idComuna()).orElseThrow(() ->
                    new ResponseStatusException(HttpStatus.NOT_FOUND, "Comuna no encontrada"));
        }
        return comunas.obtenerOCrear(
                request.nombreComuna(), request.regionId(), request.nombreRegion(), request.nombrePais()).comuna();
    }
}
