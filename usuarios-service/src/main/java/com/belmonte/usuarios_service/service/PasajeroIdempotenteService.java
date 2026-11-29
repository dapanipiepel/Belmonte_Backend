package com.belmonte.usuarios_service.service;

import com.belmonte.usuarios_service.dto.PasajeroRequest;
import com.belmonte.usuarios_service.repository.OperacionPasajeroRepository;
import com.belmonte.usuarios_service.security.IdentidadSesion;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PasajeroIdempotenteService {
    private final PasajeroOperacionTransacciones transacciones;
    private final PasajeroService pasajeros;
    private final OperacionPasajeroRepository operaciones;

    public PasajeroIdempotenteService(PasajeroOperacionTransacciones transacciones, PasajeroService pasajeros,
            OperacionPasajeroRepository operaciones) {
        this.transacciones = transacciones;
        this.pasajeros = pasajeros;
        this.operaciones = operaciones;
    }

    @Transactional(propagation = Propagation.NEVER)
    public PasajeroOperacionTransacciones.Resultado crear(String clave, IdentidadSesion actor, PasajeroRequest request) {
        validarClave(clave);
        pasajeros.validarIdentidadBasica(actor);
        String email = pasajeros.normalizarCorreo(request.email());
        try {
            return transacciones.ejecutarCreacion(clave, actor, request, email);
        } catch (DataIntegrityViolationException exception) {
            if (!operaciones.existsById(clave)) {
                throw exception;
            }
            return transacciones.ejecutarCreacion(clave, actor, request, email);
        }
    }

    public PasajeroOperacionTransacciones.Consulta consultar(String clave, IdentidadSesion actor) {
        validarClave(clave);
        return transacciones.consultar(clave, actor);
    }

    private void validarClave(String clave) {
        if (clave == null || clave.isBlank() || clave.codePointCount(0, clave.length()) > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Idempotency-Key es obligatoria y debe tener hasta 100 caracteres");
        }
    }
}
