package com.belmonte.usuarios_service.service;

import com.belmonte.usuarios_service.repository.UsuarioRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

@Component
public class AltaInicialAdminRunner implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(AltaInicialAdminRunner.class);
    private final AltaInicialAdminService altaInicial;
    private final UsuarioRepository usuarios;

    public AltaInicialAdminRunner(AltaInicialAdminService altaInicial, UsuarioRepository usuarios) {
        this.altaInicial = altaInicial;
        this.usuarios = usuarios;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            altaInicial.ejecutarSiCorresponde();
        } catch (DataIntegrityViolationException exception) {
            if (usuarios.count() > 0) {
                log.info("Alta inicial controlada omitida porque otra instancia ya registro un usuario");
                return;
            }
            throw exception;
        }
    }
}
