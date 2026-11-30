package com.belmonte.viajes_service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.belmonte.viajes_service.dto.TrasladoRequest;
import com.belmonte.viajes_service.dto.UbicacionRequest;
import com.belmonte.viajes_service.dto.AsignacionRequest;
import com.belmonte.viajes_service.dto.EditarTrasladoRequest;
import com.belmonte.viajes_service.service.MotivoValidacion;
import com.belmonte.viajes_service.model.EstadoTraslado;
import com.belmonte.viajes_service.model.HistorialEstado;
import com.belmonte.viajes_service.model.Traslado;
import com.belmonte.viajes_service.repository.EstadoTrasladoRepository;
import com.belmonte.viajes_service.repository.BarreraRecursoRepository;
import com.belmonte.viajes_service.repository.HistorialEstadoRepository;
import com.belmonte.viajes_service.repository.TrasladoRepository;
import com.belmonte.viajes_service.repository.UbicacionRepository;
import com.belmonte.viajes_service.service.TrasladoService;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class TrasladoServiceTest {

    @Test
    void rejectsEndBeforeStart() {
        TrasladoRepository traslados = mock(TrasladoRepository.class);
        UbicacionRepository ubicaciones = mock(UbicacionRepository.class);
        EstadoTrasladoRepository estados = mock(EstadoTrasladoRepository.class);
        HistorialEstadoRepository historial = mock(HistorialEstadoRepository.class);
        TrasladoService service = new TrasladoService(
                traslados, ubicaciones, estados, historial,
                mock(BarreraRecursoRepository.class));

        OffsetDateTime inicio = OffsetDateTime.now().plusDays(1);
        TrasladoRequest request = new TrasladoRequest(
                new UbicacionRequest(1L, "Origen", null, null),
                new UbicacionRequest(2L, "Destino", null, null),
                inicio,
                inicio.minusHours(1),
                null,
                Set.of(101L));

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> service.crear(request, 1L));
        assertEquals(400, error.getStatusCode().value());
        assertEquals("El termino debe ser posterior al inicio", error.getReason());
    }

    @Test
    void rejectsPastAndCurrentTravelDate() {
        TrasladoRepository traslados = mock(TrasladoRepository.class);
        UbicacionRepository ubicaciones = mock(UbicacionRepository.class);
        EstadoTrasladoRepository estados = mock(EstadoTrasladoRepository.class);
        HistorialEstadoRepository historial = mock(HistorialEstadoRepository.class);
        TrasladoService service = new TrasladoService(
                traslados, ubicaciones, estados, historial,
                mock(BarreraRecursoRepository.class));

        OffsetDateTime ahora = OffsetDateTime.now();
        for (OffsetDateTime fecha : Set.of(ahora.minusSeconds(1), ahora)) {
            TrasladoRequest request = new TrasladoRequest(
                    new UbicacionRequest(1L, "Origen", null, null),
                    new UbicacionRequest(2L, "Destino", null, null),
                    fecha,
                    fecha.plusHours(1),
                    null,
                    Set.of(101L));

            ResponseStatusException error = assertThrows(
                    ResponseStatusException.class,
                    () -> service.crear(request, 1L));
            assertEquals(400, error.getStatusCode().value());
            assertEquals("La fecha del viaje debe ser futura", error.getReason());
        }
    }

    @Test
    void rejectsCoordinatePairPartial() {
        TrasladoRepository traslados = mock(TrasladoRepository.class);
        UbicacionRepository ubicaciones = mock(UbicacionRepository.class);
        EstadoTrasladoRepository estados = mock(EstadoTrasladoRepository.class);
        HistorialEstadoRepository historial = mock(HistorialEstadoRepository.class);
        TrasladoService service = new TrasladoService(
                traslados, ubicaciones, estados, historial,
                mock(BarreraRecursoRepository.class));

        OffsetDateTime inicio = OffsetDateTime.now().plusDays(1);
        TrasladoRequest request = new TrasladoRequest(
                new UbicacionRequest(
                        1L, "Origen",
                        java.math.BigDecimal.valueOf(-33.4),
                        null),
                new UbicacionRequest(2L, "Destino", null, null),
                inicio,
                inicio.plusHours(1),
                null,
                Set.of(101L));

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> service.crear(request, 1L));
        assertEquals(400, error.getStatusCode().value());
    }

    @Test
    void createsPendingHistoryAtomically() {
        TrasladoRepository traslados = mock(TrasladoRepository.class);
        UbicacionRepository ubicaciones = mock(UbicacionRepository.class);
        EstadoTrasladoRepository estados = mock(EstadoTrasladoRepository.class);
        HistorialEstadoRepository historial = mock(HistorialEstadoRepository.class);
        when(ubicaciones.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(traslados.saveAndFlush(any())).thenAnswer(invocation -> {
            Traslado traslado = invocation.getArgument(0);
            var idField = Traslado.class.getDeclaredField("id");
            idField.setAccessible(true);
            idField.set(traslado, 10L);
            return traslado;
        });
        when(estados.findByCodigo("PENDIENTE"))
                .thenReturn(java.util.Optional.of(
                        new EstadoTraslado("PENDIENTE", "Pendiente")));

        TrasladoService service = new TrasladoService(
                traslados, ubicaciones, estados, historial,
                mock(BarreraRecursoRepository.class));

        OffsetDateTime inicio = OffsetDateTime.now().plusDays(1);
        TrasladoRequest request = new TrasladoRequest(
                new UbicacionRequest(1L, "Origen", null, null),
                new UbicacionRequest(2L, "Destino", null, null),
                inicio,
                inicio.plusHours(1),
                null,
                Set.of(101L));

        Traslado creado = service.crear(request, 1L);
        assertEquals(10L, creado.getId());
    }

    @Test
    void reassignmentRecordsActorResourcesAndReason() throws Exception {
        TrasladoRepository traslados = mock(TrasladoRepository.class);
        UbicacionRepository ubicaciones = mock(UbicacionRepository.class);
        EstadoTrasladoRepository estados = mock(EstadoTrasladoRepository.class);
        HistorialEstadoRepository historial = mock(HistorialEstadoRepository.class);
        BarreraRecursoRepository barreras = mock(BarreraRecursoRepository.class);

        Traslado traslado = new Traslado(
                1L,
                new com.belmonte.viajes_service.model.Ubicacion(1L, "Origen", null, null),
                new com.belmonte.viajes_service.model.Ubicacion(2L, "Destino", null, null),
                OffsetDateTime.parse("2026-12-01T10:00:00-03:00"),
                OffsetDateTime.parse("2026-12-01T11:00:00-03:00"),
                null,
                Set.of(101L));
        var idField = Traslado.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(traslado, 10L);
        traslado.asignar(20L, 30L);

        when(traslados.findById(10L)).thenReturn(java.util.Optional.of(traslado));
        when(traslados.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        EstadoTraslado asignado = new EstadoTraslado("ASIGNADO", "Asignado");
        when(estados.lockOperaciones())
                .thenReturn(java.util.Optional.of(new EstadoTraslado("PENDIENTE", "Pendiente")));
        when(historial.findByTraslado_IdOrderByFechaCambioDescIdDesc(10L))
                .thenReturn(java.util.List.of(new HistorialEstado(traslado, asignado, 1L, null)));
        when(estados.findByCodigo("ASIGNADO"))
                .thenReturn(java.util.Optional.of(asignado));
        when(traslados.conductorSolapado(any(), any(), any())).thenReturn(java.util.List.of());
        when(traslados.vehiculoSolapado(any(), any(), any())).thenReturn(java.util.List.of());

        TrasladoService service = new TrasladoService(
                traslados, ubicaciones, estados, historial, barreras);
        Traslado reasignado = service.asignar(
                10L,
                new AsignacionRequest(21L, 31L, "Cambio por disponibilidad"),
                99L,
                "barrera-conductor",
                "barrera-vehiculo");

        assertEquals(21L, reasignado.getConductorId());
        assertEquals(31L, reasignado.getVehiculoId());
        ArgumentCaptor<HistorialEstado> captor = ArgumentCaptor.forClass(HistorialEstado.class);
        verify(historial).save(captor.capture());
        HistorialEstado registro = captor.getValue();
        assertEquals(99L, registro.getUsuarioId());
        org.junit.jupiter.api.Assertions.assertTrue(
                registro.getMotivo().contains("conductor=20->21"));
        org.junit.jupiter.api.Assertions.assertTrue(
                registro.getMotivo().contains("vehiculo=30->31"));
        org.junit.jupiter.api.Assertions.assertTrue(
                registro.getMotivo().contains("Cambio por disponibilidad"));
    }

    @Test
    void rejectsEditingTransferInProgress() throws Exception {
        TrasladoRepository traslados = mock(TrasladoRepository.class);
        UbicacionRepository ubicaciones = mock(UbicacionRepository.class);
        EstadoTrasladoRepository estados = mock(EstadoTrasladoRepository.class);
        HistorialEstadoRepository historial = mock(HistorialEstadoRepository.class);
        BarreraRecursoRepository barreras = mock(BarreraRecursoRepository.class);

        Traslado traslado = new Traslado(
                1L,
                new com.belmonte.viajes_service.model.Ubicacion(1L, "Origen", null, null),
                new com.belmonte.viajes_service.model.Ubicacion(2L, "Destino", null, null),
                OffsetDateTime.parse("2026-12-01T10:00:00-03:00"),
                OffsetDateTime.parse("2026-12-01T11:00:00-03:00"),
                null,
                Set.of(101L));
        var idField = Traslado.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(traslado, 10L);

        EstadoTraslado enCurso = new EstadoTraslado("EN_CURSO", "En curso");
        when(estados.lockOperaciones())
                .thenReturn(java.util.Optional.of(new EstadoTraslado("PENDIENTE", "Pendiente")));
        when(traslados.findById(10L)).thenReturn(java.util.Optional.of(traslado));
        when(historial.findByTraslado_IdOrderByFechaCambioDescIdDesc(10L))
                .thenReturn(java.util.List.of(
                        new HistorialEstado(traslado, enCurso, 99L, null)));

        TrasladoService service = new TrasladoService(
                traslados, ubicaciones, estados, historial, barreras);
        EditarTrasladoRequest request = new EditarTrasladoRequest(
                new UbicacionRequest(1L, "Origen nuevo", null, null),
                new UbicacionRequest(2L, "Destino nuevo", null, null),
                OffsetDateTime.parse("2026-12-01T12:00:00-03:00"),
                OffsetDateTime.parse("2026-12-01T13:00:00-03:00"),
                null,
                "Cambio autorizado");

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> service.editar(10L, request, 99L));
        assertEquals(409, error.getStatusCode().value());
        InOrder order = inOrder(estados, traslados);
        order.verify(estados).lockOperaciones();
        order.verify(traslados).findById(10L);
    }

    @Test
    void editingUpdatesAndClearsNormalizedFlightNumber() throws Exception {
        TrasladoRepository traslados = mock(TrasladoRepository.class);
        UbicacionRepository ubicaciones = mock(UbicacionRepository.class);
        EstadoTrasladoRepository estados = mock(EstadoTrasladoRepository.class);
        HistorialEstadoRepository historial = mock(HistorialEstadoRepository.class);
        BarreraRecursoRepository barreras = mock(BarreraRecursoRepository.class);

        Traslado traslado = new Traslado(
                1L,
                new com.belmonte.viajes_service.model.Ubicacion(1L, "Origen", null, null),
                new com.belmonte.viajes_service.model.Ubicacion(2L, "Destino", null, null),
                OffsetDateTime.parse("2026-12-01T10:00:00-03:00"),
                OffsetDateTime.parse("2026-12-01T11:00:00-03:00"),
                "LA100",
                Set.of(101L));
        var idField = Traslado.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(traslado, 10L);

        EstadoTraslado pendiente = new EstadoTraslado("PENDIENTE", "Pendiente");
        when(estados.lockOperaciones()).thenReturn(java.util.Optional.of(pendiente));
        when(traslados.findById(10L)).thenReturn(java.util.Optional.of(traslado));
        when(ubicaciones.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(traslados.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(historial.findByTraslado_IdOrderByFechaCambioDescIdDesc(10L))
                .thenReturn(java.util.List.of(new HistorialEstado(traslado, pendiente, 1L, null)));
        when(estados.findByCodigo("PENDIENTE")).thenReturn(java.util.Optional.of(pendiente));

        TrasladoService service = new TrasladoService(
                traslados, ubicaciones, estados, historial, barreras);

        EditarTrasladoRequest conVuelo = new EditarTrasladoRequest(
                new UbicacionRequest(1L, "Origen nuevo", null, null),
                new UbicacionRequest(2L, "Destino nuevo", null, null),
                OffsetDateTime.parse("2026-12-01T12:00:00-03:00"),
                OffsetDateTime.parse("2026-12-01T13:00:00-03:00"),
                "  LA456  ",
                "Actualizacion de vuelo");
        Traslado actualizado = service.editar(10L, conVuelo, 99L);
        assertEquals("LA456", actualizado.getNumeroVuelo());

        EditarTrasladoRequest sinVuelo = new EditarTrasladoRequest(
                new UbicacionRequest(1L, "Origen final", null, null),
                new UbicacionRequest(2L, "Destino final", null, null),
                OffsetDateTime.parse("2026-12-01T14:00:00-03:00"),
                OffsetDateTime.parse("2026-12-01T15:00:00-03:00"),
                "   ",
                "Quitar vuelo");
        Traslado limpiado = service.editar(10L, sinVuelo, 99L);
        assertNull(limpiado.getNumeroVuelo());
    }

    @Test
    void rejectsMotivoOverUtf8ByteLimit() {
        String motivo = "á".repeat(251);
        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> MotivoValidacion.validar(motivo));
        assertEquals(400, error.getStatusCode().value());
    }
}
