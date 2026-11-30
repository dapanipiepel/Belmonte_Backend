package com.belmonte.usuarios_service.controller;

import com.belmonte.usuarios_service.dto.ConductorResumenResponse;
import com.belmonte.usuarios_service.service.UsuarioService;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/conductores")
public class ConductorController {
    private final UsuarioService usuarios;

    public ConductorController(UsuarioService usuarios) {
        this.usuarios = usuarios;
    }

    @GetMapping
    public ResponseEntity<List<ConductorResumenResponse>> listarActivos() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(usuarios.listarConductoresActivos());
    }
}
