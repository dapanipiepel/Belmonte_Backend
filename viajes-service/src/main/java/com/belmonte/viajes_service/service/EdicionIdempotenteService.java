package com.belmonte.viajes_service.service;

import com.belmonte.viajes_service.dto.EditarTrasladoRequest;
import com.belmonte.viajes_service.repository.OperacionTrasladoRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Service
public class EdicionIdempotenteService {
    private final EdicionOperacionTransacciones transacciones;
    private final OperacionTrasladoRepository operaciones;
    private final ValidacionRecursosClient recursos;
    private final ObjectMapper json;

    public EdicionIdempotenteService(EdicionOperacionTransacciones transacciones,
                                     OperacionTrasladoRepository operaciones,
                                     ValidacionRecursosClient recursos,
                                     ObjectMapper json) {
        this.transacciones = transacciones;
        this.operaciones = operaciones;
        this.recursos = recursos;
        this.json = json;
    }

    @Transactional(propagation = Propagation.NEVER)
    public EdicionOperacionTransacciones.Resultado editar(
            String clave, Long actorId, String sesionId, Long trasladoId,
            EditarTrasladoRequest request, OffsetDateTime jwtExpiraEn) {
        validarClave(clave);
        MotivoValidacion.validar(request.motivo());
        String hash = huella(actorId, trasladoId, request);

        try {
            transacciones.reservar(clave, actorId, sesionId, trasladoId, hash,
                    request, jwtExpiraEn);
        } catch (DuplicateKeyException exception) {
            if (!operaciones.existsById(clave)) {
                throw exception;
            }
        }

        EdicionOperacionTransacciones.Preparacion preparacion =
                transacciones.preparar(clave, actorId, trasladoId, request, hash);
        if (preparacion.resultado() != null) {
            return preparacion.resultado();
        }

        Long origenComunaId = request.origen().comunaId();
        if (origenComunaId == null
                || (preparacion.origenAnterior() != null && !preparacion.origenAnterior().equals(origenComunaId))) {
            try {
                origenComunaId = recursos.resolverComuna(request.origen());
            } catch (ResponseStatusException exception) {
                int status = exception.getStatusCode().value();
                if (status == HttpStatus.NOT_FOUND.value() || status == HttpStatus.BAD_REQUEST.value()) {
                    return transacciones.rechazar(
                            clave, actorId, trasladoId, request, hash,
                            status,
                            exception.getReason());
                }
                throw exception;
            }
        }
        Long destinoComunaId = request.destino().comunaId();
        if (destinoComunaId == null
                || (preparacion.destinoAnterior() != null && !preparacion.destinoAnterior().equals(destinoComunaId))) {
            try {
                destinoComunaId = recursos.resolverComuna(request.destino());
            } catch (ResponseStatusException exception) {
                int status = exception.getStatusCode().value();
                if (status == HttpStatus.NOT_FOUND.value() || status == HttpStatus.BAD_REQUEST.value()) {
                    return transacciones.rechazar(
                            clave, actorId, trasladoId, request, hash,
                            status,
                            exception.getReason());
                }
                throw exception;
            }
        }
        EditarTrasladoRequest resuelto = new EditarTrasladoRequest(
                request.origen().conComunaId(origenComunaId),
                request.destino().conComunaId(destinoComunaId),
                request.fechaHoraViaje(),
                request.fechaHoraTerminoEstimado(),
                request.numeroVuelo(),
                request.motivo(),
                request.distanciaKm(),
                request.duracionEstimadaMinutos());
        return transacciones.procesar(clave, actorId, trasladoId, resuelto, hash);
    }

    public EdicionOperacionTransacciones.Consulta consultar(
            String clave, Long actorId) {
        validarClave(clave);
        return transacciones.consultar(clave, actorId);
    }

    private void validarClave(String clave) {
        if (clave == null || clave.isBlank()
                || clave.codePointCount(0, clave.length()) > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Idempotency-Key es obligatoria y debe tener hasta 100 caracteres");
        }
    }

    private String huella(Long actorId, Long trasladoId,
                          EditarTrasladoRequest request) {
        try {
            String contenido = actorId + ":" + trasladoId + ":"
                    + json.writeValueAsString(request);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(contenido.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | tools.jackson.core.JacksonException exception) {
            throw new IllegalStateException("No se pudo calcular la huella de edicion", exception);
        }
    }

}
