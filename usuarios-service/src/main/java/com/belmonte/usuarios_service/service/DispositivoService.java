package com.belmonte.usuarios_service.service;

import com.belmonte.usuarios_service.dto.DispositivoRequest;
import com.belmonte.usuarios_service.model.DispositivoFcm;
import com.belmonte.usuarios_service.repository.DispositivoFcmRepository;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DispositivoService {
    private final DispositivoFcmRepository dispositivos;

    public DispositivoService(DispositivoFcmRepository dispositivos) {
        this.dispositivos = dispositivos;
    }

    @Transactional
    public void registrar(Long usuarioId, DispositivoRequest request) {
        String token = request.token().trim();
        String plataforma = request.plataforma().trim();
        LocalDateTime ahora = LocalDateTime.now(ZoneOffset.UTC);
        DispositivoFcm dispositivo = dispositivos.findByToken(token)
                .orElseGet(() -> new DispositivoFcm(usuarioId, token, plataforma, ahora));
        if (dispositivo.getIdDispositivo() != null) {
            dispositivo.actualizar(usuarioId, plataforma, ahora);
        }
        dispositivos.save(dispositivo);
    }

    @Transactional
    public void desregistrar(Long usuarioId, DispositivoRequest request) {
        dispositivos.findByUsuarioIdAndToken(usuarioId, request.token().trim())
                .ifPresent(dispositivo -> {
                    dispositivo.desactivar(LocalDateTime.now(ZoneOffset.UTC));
                    dispositivos.save(dispositivo);
                });
    }

    @Transactional(readOnly = true)
    public List<String> tokensActivos(Long usuarioId) {
        return dispositivos.findActiveTokensByUsuarioId(usuarioId);
    }
}
