package com.belmonte.usuarios_service.service;

import com.belmonte.usuarios_service.dto.EmpresaEstadoRequest;
import com.belmonte.usuarios_service.dto.EmpresaRequest;
import com.belmonte.usuarios_service.repository.OperacionEmpresaRepository;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Service
public class EmpresaIdempotenteService {
    private final EmpresaOperacionTransacciones transacciones;
    private final EmpresaService empresas;
    private final OperacionEmpresaRepository operaciones;
    private final ObjectMapper json;

    public EmpresaIdempotenteService(EmpresaOperacionTransacciones transacciones, EmpresaService empresas,
            OperacionEmpresaRepository operaciones, ObjectMapper json) {
        this.transacciones = transacciones;
        this.empresas = empresas;
        this.operaciones = operaciones;
        this.json = json;
    }

    @Transactional(propagation = Propagation.NEVER)
    public EmpresaOperacionTransacciones.Resultado crear(String clave, Long actor, EmpresaRequest request) {
        validarClave(clave);
        EmpresaRequest canonica = canonizar(request);
        String hash = huella(new HuellaDatos("CREAR", null, canonica.rutEmpresa(),
                canonica.razonSocial(), canonica.telefono(), canonica.email(), null));
        return ejecutar(clave, actor, new EmpresaOperacionTransacciones.Creacion(canonica), hash);
    }

    @Transactional(propagation = Propagation.NEVER)
    public EmpresaOperacionTransacciones.Resultado editar(String clave, Long actor, Long id, EmpresaRequest request) {
        validarClave(clave);
        validarId(id);
        EmpresaRequest canonica = canonizar(request);
        String hash = huella(new HuellaDatos("EDITAR", id, canonica.rutEmpresa(),
                canonica.razonSocial(), canonica.telefono(), canonica.email(), null));
        return ejecutar(clave, actor, new EmpresaOperacionTransacciones.Edicion(id, canonica), hash);
    }

    @Transactional(propagation = Propagation.NEVER)
    public EmpresaOperacionTransacciones.Resultado cambiarEstado(String clave, Long actor, Long id,
            EmpresaEstadoRequest request) {
        validarClave(clave);
        validarId(id);
        String hash = huella(new HuellaDatos("ESTADO", id, null, null, null, null, request.activa()));
        return ejecutar(clave, actor, new EmpresaOperacionTransacciones.CambioEstado(id, request.activa()), hash);
    }

    public EmpresaOperacionTransacciones.Consulta consultar(String clave, Long actor) {
        validarClave(clave);
        return transacciones.consultar(clave, actor);
    }

    private EmpresaOperacionTransacciones.Resultado ejecutar(String clave, Long actor,
            EmpresaOperacionTransacciones.Intencion intencion, String hash) {
        try {
            return transacciones.ejecutar(clave, actor, intencion, hash);
        } catch (DataIntegrityViolationException exception) {
            if (!operaciones.existsById(clave)) {
                throw exception;
            }
            return transacciones.ejecutar(clave, actor, intencion, hash);
        }
    }

    private EmpresaRequest canonizar(EmpresaRequest request) {
        String rutNormalizado = empresas.normalizarRut(request.rutEmpresa());
        return new EmpresaRequest(rutNormalizado, request.razonSocial().trim(),
                empresas.opcional(request.telefono()), empresas.opcional(request.email()));
    }

    private void validarClave(String clave) {
        if (clave == null || clave.isBlank() || clave.codePointCount(0, clave.length()) > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Idempotency-Key es obligatoria y debe tener hasta 100 caracteres");
        }
    }

    private void validarId(Long id) {
        if (id == null || id <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Empresa invalida");
        }
    }

    private String huella(HuellaDatos datos) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(json.writeValueAsBytes(datos)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 no disponible", exception);
        }
    }

    private record HuellaDatos(String operacion, Long empresaId, String rutEmpresa, String razonSocial,
            String telefono, String email, Boolean activa) {}
}
