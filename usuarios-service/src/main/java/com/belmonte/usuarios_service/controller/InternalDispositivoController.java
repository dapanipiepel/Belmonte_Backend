package com.belmonte.usuarios_service.controller;

import com.belmonte.usuarios_service.security.InternalApiAuthentication;
import com.belmonte.usuarios_service.service.DispositivoService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class InternalDispositivoController {
    private final DispositivoService dispositivos;
    private final InternalApiAuthentication authentication;

    public InternalDispositivoController(
            DispositivoService dispositivos, InternalApiAuthentication authentication) {
        this.dispositivos = dispositivos;
        this.authentication = authentication;
    }

    @GetMapping("/internal/usuarios/{usuarioId}/dispositivos-activos")
    public List<String> tokensActivos(
            @PathVariable Long usuarioId,
            @RequestHeader(value = "X-Belmonte-Internal-Secret", required = false) String secret) {
        authentication.requireValidSecret(secret);
        if (usuarioId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Usuario invalido");
        }
        return dispositivos.tokensActivos(usuarioId);
    }

    @PostMapping("/internal/dispositivos/desactivar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void desactivarTokensInvalidos(
            @RequestHeader(value = "X-Belmonte-Internal-Secret", required = false) String secret,
            @RequestBody(required = false) DesactivarTokensRequest request) {
        authentication.requireValidSecret(secret);
        if (request == null || request.tokens() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lista de tokens requerida");
        }
        dispositivos.desactivarPorTokens(request.tokens());
    }

    public record DesactivarTokensRequest(List<String> tokens) {}
}
