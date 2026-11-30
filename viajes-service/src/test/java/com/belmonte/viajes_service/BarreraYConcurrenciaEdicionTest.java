package com.belmonte.viajes_service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.belmonte.viajes_service.dto.AsignacionRequest;
import com.belmonte.viajes_service.dto.CancelacionRequest;
import com.belmonte.viajes_service.dto.EditarTrasladoRequest;
import com.belmonte.viajes_service.dto.TrasladoRequest;
import com.belmonte.viajes_service.dto.UbicacionRequest;
import com.belmonte.viajes_service.model.Traslado;
import com.belmonte.viajes_service.repository.TrasladoRepository;
import com.belmonte.viajes_service.service.AsignacionIdempotenteService;
import com.belmonte.viajes_service.service.AsignacionOperacionTransacciones;
import com.belmonte.viajes_service.service.BarreraRecursoService;
import com.belmonte.viajes_service.service.CambioTrasladoIdempotenteService;
import com.belmonte.viajes_service.service.TrasladoService;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(properties = {
        "jwt.secret=test-barrera-concurrencia-jwt-secret-minimum-32-bytes",
        "internal.api.secret=test-barrera-concurrencia-internal-secret-32b",
        "usuarios.service.uri=http://127.0.0.1:1",
        "vehiculos.service.uri=http://127.0.0.1:1",
        "barreras.recurso.lease-seconds=300",
        "spring.datasource.url=jdbc:h2:mem:barreraconcurrencia;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class BarreraYConcurrenciaEdicionTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private BarreraRecursoService barreras;
    @Autowired private AsignacionOperacionTransacciones asignacionTx;
    @Autowired private AsignacionIdempotenteService asignaciones;
    @Autowired private TrasladoService trasladoService;
    @Autowired private CambioTrasladoIdempotenteService cambios;
    @Autowired private TrasladoRepository trasladoRepository;

    @BeforeEach
    void seedStates() {
        for (String codigo : List.of("PENDIENTE", "ASIGNADO", "EN_CURSO", "FINALIZADO", "CANCELADO")) {
            jdbc.update("MERGE INTO estados_traslado (codigo_estado) KEY (codigo_estado) VALUES (?)", codigo);
        }
    }

    @Test
    void reconcilerClosesExpiredExternalBarriersAndUnlocksResource() {
        String opExpirada = UUID.randomUUID().toString();
        Long conductorId = 71001L;

        assertEquals("ABIERTA", barreras.prepararBaja(opExpirada, "CONDUCTOR", conductorId));
        assertNotNull(jdbc.queryForObject(
                "SELECT creado_en FROM barreras_recurso WHERE operacion_id = ?",
                OffsetDateTime.class, opExpirada));
        assertNotNull(jdbc.queryForObject(
                "SELECT expira_en FROM barreras_recurso WHERE operacion_id = ?",
                OffsetDateTime.class, opExpirada));

        // While active, another barrier on the same resource is rejected with 503
        assertEquals(503, assertThrows(ResponseStatusException.class,
                () -> barreras.prepararBaja(UUID.randomUUID().toString(), "CONDUCTOR", conductorId))
                .getStatusCode().value());

        // Expire lease and run reconciler (FOR UPDATE SKIP LOCKED)
        jdbc.update("UPDATE barreras_recurso SET expira_en = DATEADD('SECOND', -5, CURRENT_TIMESTAMP) "
                + "WHERE operacion_id = ?", opExpirada);
        assertEquals(1, barreras.reconciliarBarrerasExpiradas());
        assertEquals("CERRADA", jdbc.queryForObject(
                "SELECT estado FROM barreras_recurso WHERE operacion_id = ?", String.class, opExpirada));

        // Resource is now unlocked
        String nuevaOp = UUID.randomUUID().toString();
        assertEquals("ABIERTA", barreras.prepararBaja(nuevaOp, "CONDUCTOR", conductorId));
        barreras.cerrar(nuevaOp, "CONDUCTOR", conductorId);
    }

    @Test
    void reconcilerExpiresOrphanedPendingAssignmentAndReleasesItsBarriers() {
        OffsetDateTime inicio = OffsetDateTime.now(ZoneOffset.UTC).plusDays(2);
        Traslado traslado = trasladoService.crear(new TrasladoRequest(
                new UbicacionRequest(1L, "Origen reconciliacion", null, null),
                new UbicacionRequest(2L, "Destino reconciliacion", null, null),
                inicio, inicio.plusHours(1), null, Set.of(101L)), 10L);

        Long conductorId = 72001L;
        Long vehiculoId = 72002L;
        String clave = "asig-huerfana-" + UUID.randomUUID();
        AsignacionRequest req = new AsignacionRequest(conductorId, vehiculoId, "Asignacion inicial");

        // Reserve & prepare barriers without completing (simulating crash or downstream 503)
        asignacionTx.reservar(clave, 7L, "sesion-1", traslado.getId(), "hash-test", req,
                OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(10));
        asignacionTx.preparar(clave, 7L, traslado.getId(), req, "hash-test");

        assertEquals(2, jdbc.queryForObject(
                "SELECT COUNT(*) FROM barreras_recurso WHERE estado = 'ABIERTA' AND recurso_id IN (?, ?)",
                Integer.class, conductorId, vehiculoId));

        // Simulate expired lease on the pending operation
        jdbc.update("UPDATE operaciones_traslados SET creado_en = DATEADD('MINUTE', -10, CURRENT_TIMESTAMP) "
                + "WHERE clave = ?", clave);

        asignaciones.reconciliarPendientesYBarreras();

        assertEquals("EXPIRADA", jdbc.queryForObject(
                "SELECT estado_operacion FROM operaciones_traslados WHERE clave = ?", String.class, clave));
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM barreras_recurso WHERE estado = 'ABIERTA' AND recurso_id IN (?, ?)",
                Integer.class, conductorId, vehiculoId));

        // Both driver and vehicle can now be locked by a new operation
        String nuevaBarrera = UUID.randomUUID().toString();
        assertEquals("ABIERTA", barreras.prepararBaja(nuevaBarrera, "CONDUCTOR", conductorId));
        barreras.cerrar(nuevaBarrera, "CONDUCTOR", conductorId);
    }

    @Test
    void trasladoOptimisticVersionIncrementsAndRejectsStaleUpdates() {
        OffsetDateTime inicio = OffsetDateTime.now(ZoneOffset.UTC).plusDays(3);
        Traslado creado = trasladoService.crear(new TrasladoRequest(
                new UbicacionRequest(1L, "Origen version", null, null),
                new UbicacionRequest(2L, "Destino version", null, null),
                inicio, inicio.plusHours(1), "LA100", Set.of(101L)), 10L);

        Traslado copiaObsoleta = trasladoRepository.findById(creado.getId()).orElseThrow();
        Long versionInicial = copiaObsoleta.getVersion();
        assertNotNull(versionInicial);

        Traslado editado = trasladoService.editar(creado.getId(), new EditarTrasladoRequest(
                new UbicacionRequest(1L, "Origen editado", null, null),
                new UbicacionRequest(2L, "Destino editado", null, null),
                inicio.plusHours(2), inicio.plusHours(3), "LA200", "Ajuste horario"), 7L);
        assertTrue(editado.getVersion() > versionInicial);

        copiaObsoleta.asignar(999L, 888L);
        assertThrows(ObjectOptimisticLockingFailureException.class,
                () -> trasladoRepository.saveAndFlush(copiaObsoleta));
    }

    @Test
    void concurrentEditAndCancelNeverResurrectCancelledTransfer() throws Exception {
        OffsetDateTime inicio = OffsetDateTime.now(ZoneOffset.UTC).plusDays(4);
        Traslado traslado = trasladoService.crear(new TrasladoRequest(
                new UbicacionRequest(1L, "Origen carrera", null, null),
                new UbicacionRequest(2L, "Destino carrera", null, null),
                inicio, inicio.plusHours(1), null, Set.of(101L)), 10L);

        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var editFuture = executor.submit(() -> {
                start.await();
                try {
                    trasladoService.editar(traslado.getId(), new EditarTrasladoRequest(
                            new UbicacionRequest(1L, "Origen editado carrera", null, null),
                            new UbicacionRequest(2L, "Destino editado carrera", null, null),
                            inicio.plusHours(2), inicio.plusHours(3), "LA300", "Edicion concurrente"), 7L);
                    return 200;
                } catch (ResponseStatusException ex) {
                    return ex.getStatusCode().value();
                }
            });
            var cancelFuture = executor.submit(() -> {
                start.await();
                return cambios.cancelar(UUID.randomUUID().toString(), 7L, traslado.getId(),
                        new CancelacionRequest("Cancelacion concurrente"), true, false, false).codigo();
            });

            start.countDown();
            int editStatus = editFuture.get(15, TimeUnit.SECONDS);
            int cancelStatus = cancelFuture.get(15, TimeUnit.SECONDS);

            assertEquals(200, cancelStatus);
            assertTrue(List.of(200, 409).contains(editStatus));
            Traslado recargado = trasladoService.buscar(traslado.getId()).orElseThrow();
            assertEquals("CANCELADO", trasladoService.estadoActual(recargado));
        }
    }
}
