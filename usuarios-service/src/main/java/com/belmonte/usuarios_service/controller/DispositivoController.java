package com.belmonte.usuarios_service.controller;

import com.belmonte.usuarios_service.dto.DispositivoRequest;
import com.belmonte.usuarios_service.dto.MensajeResponse;
import com.belmonte.usuarios_service.security.IdentidadSesion;
import com.belmonte.usuarios_service.service.DispositivoService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dispositivos")
public class DispositivoController {
    private final DispositivoService dispositivos;

    public DispositivoController(DispositivoService dispositivos) {
        this.dispositivos = dispositivos;
    }

    @PostMapping
    public ResponseEntity<MensajeResponse> registrar(@Valid @RequestBody DispositivoRequest request) {
        dispositivos.registrar(IdentidadSesion.actual().usuarioId(), request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new MensajeResponse("Dispositivo registrado."));
    }

    @DeleteMapping
    public ResponseEntity<MensajeResponse> desregistrar(@Valid @RequestBody DispositivoRequest request) {
        dispositivos.desregistrar(IdentidadSesion.actual().usuarioId(), request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new MensajeResponse("Dispositivo desregistrado."));
    }
}
