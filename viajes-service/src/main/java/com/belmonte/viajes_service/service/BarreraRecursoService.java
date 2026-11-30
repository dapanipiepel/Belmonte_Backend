package com.belmonte.viajes_service.service;

import com.belmonte.viajes_service.model.BarreraRecurso;
import com.belmonte.viajes_service.repository.BarreraRecursoRepository;
import com.belmonte.viajes_service.repository.EstadoTrasladoRepository;
import com.belmonte.viajes_service.repository.TrasladoRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BarreraRecursoService {
    private static final Logger log = LoggerFactory.getLogger(BarreraRecursoService.class);
    private static final long DEFAULT_LEASE_SECONDS = 300L;
    private static final int RECONCILIACION_BATCH_SIZE = 100;

    private final BarreraRecursoRepository barreras;
    private final EstadoTrasladoRepository estados;
    private final TrasladoRepository traslados;
    private final TrasladoService trasladoService;
    private final long leaseSeconds;

    @Autowired
    public BarreraRecursoService(BarreraRecursoRepository barreras, EstadoTrasladoRepository estados,
                                 TrasladoRepository traslados, TrasladoService trasladoService,
                                 @Value("${barreras.recurso.lease-seconds:300}") long leaseSeconds) {
        if (leaseSeconds <= 0) {
            throw new IllegalStateException("barreras.recurso.lease-seconds debe ser mayor a cero");
        }
        this.barreras = barreras;
        this.estados = estados;
        this.traslados = traslados;
        this.trasladoService = trasladoService;
        this.leaseSeconds = leaseSeconds;
    }

    public BarreraRecursoService(BarreraRecursoRepository barreras, EstadoTrasladoRepository estados,
                                 TrasladoRepository traslados, TrasladoService trasladoService) {
        this(barreras, estados, traslados, trasladoService, DEFAULT_LEASE_SECONDS);
    }

    @Transactional
    public String prepararBaja(String operacionId, String tipo, Long recursoId) {
        return preparar(operacionId, tipo, recursoId, "BAJA");
    }

    @Transactional
    public String preparar(String operacionId, String tipo, Long recursoId, String proposito) {
        validar(operacionId, tipo, recursoId);
        validarProposito(proposito);
        bloquearOperaciones();
        OffsetDateTime ahora = ahora();
        var anterior = barreras.findById(operacionId);
        if (anterior.isPresent()) {
            var barrera = anterior.get();
            validarRecurso(barrera, tipo, recursoId, proposito);
            if (barrera.estaExpirada(ahora)) {
                barrera.cerrar();
                barreras.saveAndFlush(barrera);
            }
            return barrera.getEstado();
        }
        cerrarExpiradasDeRecurso(tipo, recursoId, ahora);
        if (barreras.existsActiva(tipo, recursoId, ahora)) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Recurso con operacion pendiente");
        }
        var barrera = new BarreraRecurso(
                operacionId, tipo, recursoId, proposito, ahora, ahora.plusSeconds(leaseSeconds));
        if ("BAJA".equals(proposito)) {
            var viajes = tipo.equals("CONDUCTOR")
                    ? traslados.findByConductorId(recursoId) : traslados.findByVehiculoId(recursoId);
            if (viajes.stream().anyMatch(t -> List.of("ASIGNADO", "EN_CURSO")
                    .contains(trasladoService.estadoActual(t)))) {
                barrera.rechazar();
            }
        }
        barreras.saveAndFlush(barrera);
        return barrera.getEstado();
    }

    @Transactional
    public void cerrar(String operacionId, String tipo, Long recursoId) {
        cerrar(operacionId, tipo, recursoId, "BAJA");
    }

    @Transactional
    public void cerrar(String operacionId, String tipo, Long recursoId, String proposito) {
        validar(operacionId, tipo, recursoId);
        validarProposito(proposito);
        bloquearOperaciones();
        var barrera = barreras.findById(operacionId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.CONFLICT, "Barrera inexistente"));
        validarRecurso(barrera, tipo, recursoId, proposito);
        if ("RECHAZADA".equals(barrera.getEstado())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Barrera rechazada");
        }
        barrera.cerrar();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean prepararAsignacion(String conductorOperacion, Long conductorId,
                                      String vehiculoOperacion, Long vehiculoId) {
        validar(conductorOperacion, "CONDUCTOR", conductorId);
        validar(vehiculoOperacion, "VEHICULO", vehiculoId);
        bloquearOperaciones();
        OffsetDateTime ahora = ahora();
        if (algunaBarreraAsignacionExpiradaOCerrada(conductorOperacion, "CONDUCTOR", conductorId, ahora)
                || algunaBarreraAsignacionExpiradaOCerrada(vehiculoOperacion, "VEHICULO", vehiculoId, ahora)) {
            cerrarBarreraAsignacionSiExiste(conductorOperacion);
            cerrarBarreraAsignacionSiExiste(vehiculoOperacion);
            return false;
        }
        prepararRecursoAsignacion(conductorOperacion, "CONDUCTOR", conductorId, ahora);
        prepararRecursoAsignacion(vehiculoOperacion, "VEHICULO", vehiculoId, ahora);
        return true;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean verificarAsignacionActiva(String conductorOperacion, Long conductorId,
                                             String vehiculoOperacion, Long vehiculoId) {
        bloquearOperaciones();
        OffsetDateTime ahora = ahora();
        boolean conductorOk = verificarRecursoAsignacionActivo(conductorOperacion, "CONDUCTOR", conductorId, ahora);
        boolean vehiculoOk = verificarRecursoAsignacionActivo(vehiculoOperacion, "VEHICULO", vehiculoId, ahora);
        if (!conductorOk || !vehiculoOk) {
            cerrarBarreraAsignacionSiExiste(conductorOperacion);
            cerrarBarreraAsignacionSiExiste(vehiculoOperacion);
            return false;
        }
        return true;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void verificarAsignacion(String conductorOperacion, Long conductorId,
                                    String vehiculoOperacion, Long vehiculoId) {
        if (!verificarAsignacionActiva(conductorOperacion, conductorId, vehiculoOperacion, vehiculoId)) {
            throw new IllegalStateException("Barrera de asignacion expirada o ya cerrada");
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void cerrarAsignacion(String conductorOperacion, Long conductorId,
                                 String vehiculoOperacion, Long vehiculoId) {
        bloquearOperaciones();
        eliminarSiExiste(conductorOperacion, "CONDUCTOR", conductorId);
        eliminarSiExiste(vehiculoOperacion, "VEHICULO", vehiculoId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void liberarBarrerasAsignacionExpiradas(String conductorOperacion, String vehiculoOperacion) {
        bloquearOperaciones();
        cerrarBarreraAsignacionSiExiste(conductorOperacion);
        cerrarBarreraAsignacionSiExiste(vehiculoOperacion);
    }

    @Transactional
    public int reconciliarBarrerasExpiradas() {
        OffsetDateTime ahora = ahora();
        List<String> candidatas = barreras.findIdsExpiradas(ahora, PageRequest.of(0, RECONCILIACION_BATCH_SIZE));
        if (candidatas.isEmpty()) {
            return 0;
        }
        List<BarreraRecurso> bloqueadas = barreras.findExpiradasForUpdateSkipLocked(candidatas, ahora);
        int cerradas = 0;
        for (BarreraRecurso barrera : bloqueadas) {
            if (barrera.estaExpirada(ahora)) {
                barrera.cerrar();
                cerradas++;
                log.warn("Barrera expirada cerrada por reconciliacion (operacionId={}, tipo={}, recursoId={}, proposito={})",
                        barrera.getOperacionId(), barrera.getTipoRecurso(),
                        barrera.getRecursoId(), barrera.getProposito());
            }
        }
        if (cerradas > 0) {
            barreras.flush();
        }
        return cerradas;
    }

    public long leaseSeconds() {
        return leaseSeconds;
    }

    private boolean algunaBarreraAsignacionExpiradaOCerrada(
            String id, String tipo, Long recursoId, OffsetDateTime ahora) {
        var existente = barreras.findById(id);
        if (existente.isEmpty()) {
            return false;
        }
        var barrera = existente.get();
        validarRecurso(barrera, tipo, recursoId, "ASIGNACION");
        return !"ABIERTA".equals(barrera.getEstado()) || barrera.estaExpirada(ahora);
    }

    private void prepararRecursoAsignacion(String id, String tipo, Long recursoId, OffsetDateTime ahora) {
        var existente = barreras.findById(id);
        if (existente.isPresent()) {
            validarRecurso(existente.get(), tipo, recursoId, "ASIGNACION");
            if (!"ABIERTA".equals(existente.get().getEstado()) || existente.get().estaExpirada(ahora)) {
                throw new IllegalStateException("Barrera de asignacion expirada o ya cerrada");
            }
        } else {
            cerrarExpiradasDeRecurso(tipo, recursoId, ahora);
            if (barreras.existsActiva(tipo, recursoId, ahora)) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Recurso con operacion pendiente");
            }
            barreras.saveAndFlush(new BarreraRecurso(
                    id, tipo, recursoId, "ASIGNACION", ahora, ahora.plusSeconds(leaseSeconds)));
        }
    }

    private boolean verificarRecursoAsignacionActivo(
            String id, String tipo, Long recursoId, OffsetDateTime ahora) {
        var existente = barreras.findById(id);
        if (existente.isEmpty()) {
            return false;
        }
        var barrera = existente.get();
        validarRecurso(barrera, tipo, recursoId, "ASIGNACION");
        return "ABIERTA".equals(barrera.getEstado()) && !barrera.estaExpirada(ahora);
    }

    private void eliminarSiExiste(String id, String tipo, Long recursoId) {
        var existente = barreras.findById(id);
        if (existente.isPresent()) {
            validarRecurso(existente.get(), tipo, recursoId, "ASIGNACION");
            barreras.delete(existente.get());
        }
    }

    private void cerrarBarreraAsignacionSiExiste(String id) {
        barreras.findById(id).ifPresent(barrera -> {
            if ("ASIGNACION".equals(barrera.getProposito())) {
                barreras.delete(barrera);
            }
        });
    }

    private void cerrarExpiradasDeRecurso(String tipo, Long recursoId, OffsetDateTime ahora) {
        List<BarreraRecurso> expiradas = barreras.findExpiradasPorRecurso(tipo, recursoId, ahora);
        if (expiradas.isEmpty()) {
            return;
        }
        for (BarreraRecurso barrera : expiradas) {
            barrera.cerrar();
            log.warn("Barrera expirada cerrada al validar disponibilidad (operacionId={}, tipo={}, recursoId={}, proposito={})",
                    barrera.getOperacionId(), barrera.getTipoRecurso(),
                    barrera.getRecursoId(), barrera.getProposito());
        }
        barreras.flush();
    }

    private void bloquearOperaciones() {
        estados.lockOperaciones().orElseThrow(() ->
                new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Estado PENDIENTE no configurado"));
    }

    private OffsetDateTime ahora() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }

    private void validar(String operacionId, String tipo, Long recursoId) {
        try {
            if (operacionId == null || !UUID.fromString(operacionId).toString().equals(operacionId)) {
                throw new IllegalArgumentException("UUID invalido");
            }
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Identificador de operacion invalido");
        }
        if ((!"CONDUCTOR".equals(tipo) && !"VEHICULO".equals(tipo)) || recursoId == null || recursoId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Recurso invalido");
        }
    }

    private void validarRecurso(BarreraRecurso barrera, String tipo, Long recursoId, String proposito) {
        if (!barrera.getTipoRecurso().equals(tipo) || !barrera.getRecursoId().equals(recursoId)
                || !barrera.getProposito().equals(proposito)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Identificador de operacion reutilizado");
        }
    }

    private void validarProposito(String proposito) {
        if (!"BAJA".equals(proposito) && !"CAMBIO_COMPATIBLE".equals(proposito)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Proposito de barrera invalido");
        }
    }
}
