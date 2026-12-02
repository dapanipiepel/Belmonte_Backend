package com.belmonte.viajes_service.service;

import com.belmonte.viajes_service.dto.AsignacionRequest;
import com.belmonte.viajes_service.dto.CancelacionRequest;
import com.belmonte.viajes_service.dto.EstadoRequest;
import com.belmonte.viajes_service.dto.EditarTrasladoRequest;
import com.belmonte.viajes_service.dto.HistorialTrasladoResponse;
import com.belmonte.viajes_service.dto.TrasladoRequest;
import com.belmonte.viajes_service.dto.UbicacionRequest;
import com.belmonte.viajes_service.model.EstadoTraslado;
import com.belmonte.viajes_service.model.HistorialEstado;
import com.belmonte.viajes_service.model.Traslado;
import com.belmonte.viajes_service.model.Ubicacion;
import com.belmonte.viajes_service.repository.EstadoTrasladoRepository;
import com.belmonte.viajes_service.repository.BarreraRecursoRepository;
import com.belmonte.viajes_service.repository.HistorialEstadoRepository;
import com.belmonte.viajes_service.repository.TrasladoRepository;
import com.belmonte.viajes_service.repository.UbicacionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

@Service
public class TrasladoService {

    private static final Duration SEPARACION = Duration.ofMinutes(1);

    private final TrasladoRepository trasladoRepository;
    private final UbicacionRepository ubicacionRepository;
    private final EstadoTrasladoRepository estadoRepository;
    private final HistorialEstadoRepository historialRepository;
    private final BarreraRecursoRepository barreras;
    private final ApplicationEventPublisher events;
    private final TarifaTrasladoService tarifaService;

    @Autowired
    public TrasladoService(TrasladoRepository trasladoRepository,
                           UbicacionRepository ubicacionRepository,
                           EstadoTrasladoRepository estadoRepository,
                           HistorialEstadoRepository historialRepository,
                           BarreraRecursoRepository barreras,
                           ApplicationEventPublisher events,
                           TarifaTrasladoService tarifaService) {
        this.trasladoRepository = trasladoRepository;
        this.ubicacionRepository = ubicacionRepository;
        this.estadoRepository = estadoRepository;
        this.historialRepository = historialRepository;
        this.barreras = barreras;
        this.events = events;
        this.tarifaService = tarifaService;
    }

    public TrasladoService(TrasladoRepository trasladoRepository,
                           UbicacionRepository ubicacionRepository,
                           EstadoTrasladoRepository estadoRepository,
                           HistorialEstadoRepository historialRepository,
                           BarreraRecursoRepository barreras,
                           ApplicationEventPublisher events) {
        this(trasladoRepository, ubicacionRepository, estadoRepository, historialRepository,
                barreras, events, TarifaTrasladoService.conValoresPorDefecto());
    }

    public TrasladoService(TrasladoRepository trasladoRepository,
                           UbicacionRepository ubicacionRepository,
                           EstadoTrasladoRepository estadoRepository,
                           HistorialEstadoRepository historialRepository,
                           BarreraRecursoRepository barreras) {
        this(trasladoRepository, ubicacionRepository, estadoRepository, historialRepository,
                barreras, event -> {}, TarifaTrasladoService.conValoresPorDefecto());
    }

    @Transactional
    public Traslado crear(TrasladoRequest request, Long solicitanteId) {
        validarHorario(request.fechaHoraViaje(),
                request.fechaHoraTerminoEstimado());
        if (!request.fechaHoraViaje().isAfter(OffsetDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La fecha del viaje debe ser futura");
        }
        validarCoordenadas(request.origen());
        validarCoordenadas(request.destino());

        if (request.origen().comunaId() == null || request.destino().comunaId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe indicar comunaId o comuna");
        }
        if (request.origen().comunaId().equals(request.destino().comunaId())
                && request.origen().direccion().equalsIgnoreCase(
                        request.destino().direccion())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Origen y destino deben ser diferentes");
        }

        Ubicacion origen = ubicacionRepository.save(
                crearUbicacion(request.origen()));
        Ubicacion destino = ubicacionRepository.save(
                crearUbicacion(request.destino()));

        Traslado traslado = new Traslado(
                solicitanteId,
                origen,
                destino,
                request.fechaHoraViaje(),
                request.fechaHoraTerminoEstimado(),
                request.numeroVuelo(),
                request.pasajeroIds());
        aplicarTarifa(traslado, tarifaService.calcular(
                request.distanciaKm(),
                request.duracionEstimadaMinutos(),
                request.categoriaVehiculo(),
                origen,
                destino,
                request.fechaHoraViaje(),
                request.fechaHoraTerminoEstimado()));
        traslado = trasladoRepository.saveAndFlush(traslado);

        EstadoTraslado pendiente = estadoRepository.findByCodigo("PENDIENTE")
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "Estado inicial PENDIENTE no configurado"));
        historialRepository.save(new HistorialEstado(
                traslado, pendiente, solicitanteId, null));

        return traslado;
    }

    public List<Traslado> misSolicitudes(Long solicitanteId) {
        return trasladoRepository
                .findBySolicitanteIdOrderByFechaHoraViajeDesc(solicitanteId);
    }

    public List<Traslado> misViajes(Long conductorId) {
        return trasladoRepository
                .findByConductorIdOrderByFechaHoraViajeDesc(conductorId);
    }

    public List<Traslado> buscarTodos() {
        return trasladoRepository.findAll();
    }

    public List<Traslado> buscarPendientes() {
        return trasladoRepository.findAll().stream()
                .filter(traslado -> "PENDIENTE".equals(estadoActual(traslado)))
                .toList();
    }

    public Optional<Traslado> buscar(Long id) {
        return trasladoRepository.findById(id);
    }

    public String estadoActual(Traslado traslado) {
        return historialRepository
                .findByTraslado_IdOrderByFechaCambioDescIdDesc(traslado.getId())
                .stream()
                .findFirst()
                .map(historial -> historial.getEstado().getCodigo())
                .orElse("PENDIENTE");
    }

    public List<HistorialTrasladoResponse> historial(Long trasladoId) {
        if (!trasladoRepository.existsById(trasladoId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Traslado no encontrado");
        }
        return historialRepository
                .findByTraslado_IdOrderByFechaCambioDescIdDesc(trasladoId)
                .stream()
                .sorted(java.util.Comparator.comparing(HistorialEstado::getFechaCambio,
                                java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder()))
                        .thenComparing(HistorialEstado::getId,
                                java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())))
                .map(HistorialTrasladoResponse::from)
                .toList();
    }

    public Traslado asignar(Long trasladoId, AsignacionRequest request, Long actorId,
                            String barreraConductor, String barreraVehiculo) {
        return asignar(trasladoId, request, actorId, barreraConductor, barreraVehiculo, null);
    }

    public Traslado asignar(Long trasladoId, AsignacionRequest request, Long actorId,
                            String barreraConductor, String barreraVehiculo, String tipoVehiculo) {
        bloquearOperaciones();
        Traslado traslado = trasladoRepository.findById(trasladoId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Traslado no encontrado"));
        String estado = estadoActual(traslado);
        if (!"PENDIENTE".equals(estado) && !"ASIGNADO".equals(estado)
                && !"EN_CURSO".equals(estado)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "El traslado no admite reasignacion");
        }
        OffsetDateTime ahora = OffsetDateTime.now(ZoneOffset.UTC);
        if (barreras.existsActivaExcluyendo("CONDUCTOR", request.conductorId(), barreraConductor, ahora)
                || barreras.existsActivaExcluyendo("VEHICULO", request.vehiculoId(), barreraVehiculo, ahora)) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Recurso con operacion pendiente");
        }

        OffsetDateTime inicio = traslado.getFechaHoraViaje()
                .withOffsetSameInstant(ZoneOffset.UTC);
        OffsetDateTime termino = traslado.getFechaHoraTerminoEstimado()
                .withOffsetSameInstant(ZoneOffset.UTC)
                .plus(SEPARACION);

        verificarSolapamientos(
                request.conductorId(), request.vehiculoId(),
                trasladoId, inicio, termino);
        if ("EN_CURSO".equals(estado)) {
            verificarRecursosEnCurso(request.conductorId(), request.vehiculoId(), trasladoId);
        }

        Long conductorAnterior = traslado.getConductorId();
        Long vehiculoAnterior = traslado.getVehiculoId();
        traslado.asignar(request.conductorId(), request.vehiculoId());
        aplicarTarifa(traslado, tarifaService.recalcular(traslado, tipoVehiculo));
        traslado = trasladoRepository.saveAndFlush(traslado);
        String motivo = construirMotivoReasignacion(
                conductorAnterior, vehiculoAnterior,
                request.conductorId(), request.vehiculoId(),
                request.motivo());
        registrarEstado(
                traslado, "EN_CURSO".equals(estado) ? "EN_CURSO" : "ASIGNADO", actorId,
                "PENDIENTE".equals(estado) ? null : motivo);
        publicarNotificacion(List.of(request.conductorId()), traslado,
                "EN_CURSO".equals(estado) ? "EN_CURSO" : "ASIGNADO",
                "Nuevo traslado asignado",
                "Origen: " + traslado.getOrigen().getDireccion()
                        + "; destino: " + traslado.getDestino().getDireccion());
        return traslado;
    }

    @Transactional
    public Traslado editar(Long trasladoId, EditarTrasladoRequest request, Long actorId) {
        bloquearOperaciones();
        Traslado traslado = trasladoRepository.findById(trasladoId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Traslado no encontrado"));
        String estado = estadoActual(traslado);
        if (!List.of("PENDIENTE", "ASIGNADO").contains(estado)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Solo se puede editar la ruta de traslados pendientes o asignados");
        }

        validarHorario(request.fechaHoraViaje(), request.fechaHoraTerminoEstimado());
        validarCoordenadas(request.origen());
        validarCoordenadas(request.destino());
        if (request.origen().comunaId() == null || request.destino().comunaId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe indicar comunaId o comuna");
        }
        if (request.origen().comunaId().equals(request.destino().comunaId())
                && request.origen().direccion().equalsIgnoreCase(request.destino().direccion())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Origen y destino deben ser diferentes");
        }

        if (traslado.getConductorId() != null && traslado.getVehiculoId() != null) {
            OffsetDateTime inicio = request.fechaHoraViaje().withOffsetSameInstant(ZoneOffset.UTC);
            OffsetDateTime termino = request.fechaHoraTerminoEstimado()
                    .withOffsetSameInstant(ZoneOffset.UTC).plus(SEPARACION);
            verificarSolapamientos(
                    traslado.getConductorId(), traslado.getVehiculoId(),
                    trasladoId, inicio, termino);
            verificarInicioMientrasRecursoEnCurso(
                    traslado.getConductorId(),
                    traslado.getVehiculoId(),
                    trasladoId,
                    request.fechaHoraViaje());
        }

        MotivoValidacion.validar(request.motivo());
        Ubicacion origen = ubicacionRepository.save(crearUbicacion(request.origen()));
        Ubicacion destino = ubicacionRepository.save(crearUbicacion(request.destino()));
        traslado.cambiarRuta(origen, destino,
                request.fechaHoraViaje(), request.fechaHoraTerminoEstimado(),
                normalizarNumeroVuelo(request.numeroVuelo()));
        boolean tieneCoordenadasNuevas = origen.getLatitud() != null && origen.getLongitud() != null
                && destino.getLatitud() != null && destino.getLongitud() != null;
        java.math.BigDecimal distanciaParaCalculo = request.distanciaKm() != null
                ? request.distanciaKm()
                : (tieneCoordenadasNuevas ? null : traslado.getDistanciaKm());
        aplicarTarifa(traslado, tarifaService.calcular(
                distanciaParaCalculo,
                request.duracionEstimadaMinutos(),
                traslado.getCategoriaVehiculo(),
                origen,
                destino,
                request.fechaHoraViaje(),
                request.fechaHoraTerminoEstimado()));
        traslado = trasladoRepository.saveAndFlush(traslado);
        registrarEstado(traslado, estado, actorId,
                request.motivo() == null || request.motivo().isBlank()
                        ? "Edicion de ruta y horario"
                        : "Edicion de ruta y horario: " + request.motivo().trim());
        return traslado;
    }

    Traslado cambiarEstado(Long trasladoId, EstadoRequest request, Long actorId) {
        Traslado traslado = trasladoRepository.findById(trasladoId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Traslado no encontrado"));
        if (!actorEsConductor(traslado, actorId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Solo el conductor asignado puede cambiar el estado");
        }

        String estadoActual = estadoActual(traslado);
        String nuevo = request.estado();
        if (!transicionPermitida(estadoActual, nuevo)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Transicion invalida desde " + estadoActual);
        }

        if ("EN_CURSO".equals(nuevo)) {
            verificarRecursosEnCurso(traslado.getConductorId(), traslado.getVehiculoId(), trasladoId);
        }

        if ("FINALIZADO".equals(nuevo)) {
            aplicarTarifa(traslado, tarifaService.recalcular(traslado, null));
            traslado = trasladoRepository.saveAndFlush(traslado);
        }

        registrarEstado(
                traslado, nuevo, actorId,
                request.motivo());
        if ("EN_CURSO".equals(nuevo) || "FINALIZADO".equals(nuevo)) {
            publicarNotificacion(List.of(traslado.getSolicitanteId()), traslado, nuevo,
                    "Actualización de traslado", "El traslado ahora está " + nuevo + ".");
        }
        return traslado;
    }

    Traslado cancelar(Long trasladoId, CancelacionRequest request, Long actorId,
                      boolean administrador, boolean solicitante, boolean conductor) {
        Traslado traslado = trasladoRepository.findById(trasladoId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Traslado no encontrado"));
        if (!administrador && !(solicitante && traslado.getSolicitanteId().equals(actorId))
                && !(conductor && actorId.equals(traslado.getConductorId()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Sin permiso para cancelar el traslado");
        }
        String estado = estadoActual(traslado);
        if (!List.of("PENDIENTE", "ASIGNADO", "EN_CURSO").contains(estado)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "El traslado no admite cancelacion");
        }
        if (!administrador && !(solicitante && traslado.getSolicitanteId().equals(actorId))
                && "PENDIENTE".equals(estado)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "El conductor no puede cancelar un traslado pendiente");
        }
        registrarEstado(
                traslado, "CANCELADO", actorId, request.motivo());
        List<Long> destinatarios = new java.util.ArrayList<>(2);
        if (!traslado.getSolicitanteId().equals(actorId)) {
            destinatarios.add(traslado.getSolicitanteId());
        }
        if (traslado.getConductorId() != null && !traslado.getConductorId().equals(actorId)) {
            destinatarios.add(traslado.getConductorId());
        }
        if (!destinatarios.isEmpty()) {
            publicarNotificacion(destinatarios, traslado, "CANCELADO",
                    "Traslado cancelado", "El traslado #" + traslado.getId() + " fue cancelado.");
        }
        return traslado;
    }

    private void publicarNotificacion(
            List<Long> usuarioIds, Traslado traslado, String estado, String titulo, String cuerpo) {
        events.publishEvent(new NotificacionPushEvento(
                usuarioIds, traslado.getId(), estado, titulo, cuerpo));
    }

    private void aplicarTarifa(Traslado traslado, TarifaTrasladoService.ResultadoTarifa tarifa) {
        traslado.actualizarTarifa(
                tarifa.distanciaKm(),
                tarifa.duracionEstimadaMinutos(),
                tarifa.categoriaVehiculo(),
                tarifa.montoCalculado());
    }

    private String normalizarNumeroVuelo(String numeroVuelo) {
        if (numeroVuelo == null || numeroVuelo.isBlank()) {
            return null;
        }
        return numeroVuelo.trim();
    }

    private Ubicacion crearUbicacion(UbicacionRequest request) {
        return new Ubicacion(
                request.comunaId(),
                request.direccion(),
                request.latitud(),
                request.longitud());
    }

    private void validarCoordenadas(UbicacionRequest request) {
        if ((request.latitud() == null) != (request.longitud() == null)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Latitud y longitud deben suministrarse juntas");
        }
    }

    private void validarHorario(OffsetDateTime inicio, OffsetDateTime termino) {
        if (inicio == null || termino == null
                || !termino.isAfter(inicio)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "El termino debe ser posterior al inicio");
        }
    }

    private void verificarSolapamientos(Long conductorId, Long vehiculoId,
                                        Long trasladoId,
                                        OffsetDateTime inicio,
                                        OffsetDateTime termino) {
        List<Traslado> conductor = trasladoRepository.conductorSolapado(
                conductorId, inicio.minus(SEPARACION), termino);
        if (conductor.stream().anyMatch(t -> !t.getId().equals(trasladoId)
                && List.of("PENDIENTE", "ASIGNADO", "EN_CURSO")
                        .contains(estadoActual(t)))) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Conductor ocupado en el horario solicitado");
        }
        List<Traslado> vehiculo = trasladoRepository.vehiculoSolapado(
                vehiculoId, inicio.minus(SEPARACION), termino);
        if (vehiculo.stream().anyMatch(t -> !t.getId().equals(trasladoId)
                && List.of("PENDIENTE", "ASIGNADO", "EN_CURSO")
                        .contains(estadoActual(t)))) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Vehiculo ocupado en el horario solicitado");
        }
    }

    void bloquearOperaciones() {
        estadoRepository.lockOperaciones().orElseThrow(() -> new ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR, "Estado PENDIENTE no configurado"));
    }

    private void verificarRecursosEnCurso(Long conductorId, Long vehiculoId, Long trasladoId) {
        boolean ocupado = trasladoRepository.findByConductorId(conductorId).stream()
                .anyMatch(t -> !t.getId().equals(trasladoId) && "EN_CURSO".equals(estadoActual(t)))
                || trasladoRepository.findByVehiculoId(vehiculoId).stream()
                .anyMatch(t -> !t.getId().equals(trasladoId) && "EN_CURSO".equals(estadoActual(t)));
        if (ocupado) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Hay un viaje en curso con esos recursos");
        }
    }

    private void verificarInicioMientrasRecursoEnCurso(
            Long conductorId, Long vehiculoId, Long trasladoId,
            OffsetDateTime nuevoInicio) {
        boolean ocupado = trasladoRepository.findByConductorId(conductorId).stream()
                .anyMatch(t -> !t.getId().equals(trasladoId)
                        && "EN_CURSO".equals(estadoActual(t))
                        && !nuevoInicio.isBefore(t.getFechaHoraViaje()))
                || trasladoRepository.findByVehiculoId(vehiculoId).stream()
                .anyMatch(t -> !t.getId().equals(trasladoId)
                        && "EN_CURSO".equals(estadoActual(t))
                        && !nuevoInicio.isBefore(t.getFechaHoraViaje()));
        if (ocupado) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "No puede iniciarse un viaje mientras otro traslado esta EN_CURSO");
        }
    }

    private void registrarEstado(Traslado traslado, String codigo,
                                 Long actorId, String motivo) {
        MotivoValidacion.validarPersistido(motivo);
        EstadoTraslado estado = estadoRepository.findByCodigo(codigo)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "Estado no configurado: " + codigo));
        historialRepository.save(new HistorialEstado(
                traslado, estado, actorId, motivo));
    }

    private String construirMotivoReasignacion(
            Long conductorAnterior, Long vehiculoAnterior,
            Long conductorNuevo, Long vehiculoNuevo, String motivo) {
        MotivoValidacion.validar(motivo);
        String detalle = motivo == null || motivo.isBlank()
                ? "Reasignacion"
                : "Reasignacion: " + motivo.trim();
        String construido = detalle
                + "; conductor=" + conductorAnterior + "->" + conductorNuevo
                + "; vehiculo=" + vehiculoAnterior + "->" + vehiculoNuevo;
        MotivoValidacion.validarPersistido(construido);
        return construido;
    }

    private boolean transicionPermitida(String actual, String nuevo) {
        return switch (actual) {
            case "ASIGNADO" -> "EN_CURSO".equals(nuevo);
            case "EN_CURSO" -> "FINALIZADO".equals(nuevo);
            default -> false;
        };
    }

    private boolean actorEsConductor(Traslado traslado, Long actorId) {
        return traslado.getConductorId() != null
                && traslado.getConductorId().equals(actorId);
    }
}
