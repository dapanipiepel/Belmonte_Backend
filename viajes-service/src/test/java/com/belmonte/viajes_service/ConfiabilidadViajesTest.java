package com.belmonte.viajes_service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.belmonte.viajes_service.dto.AsignacionRequest;
import com.belmonte.viajes_service.dto.EditarTrasladoRequest;
import com.belmonte.viajes_service.dto.TrasladoRequest;
import com.belmonte.viajes_service.dto.UbicacionRequest;
import com.belmonte.viajes_service.model.Traslado;
import com.belmonte.viajes_service.service.EdicionIdempotenteService;
import com.belmonte.viajes_service.service.MotivoValidacion;
import com.belmonte.viajes_service.service.TrasladoService;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(properties = {
        "jwt.secret=test-confiabilidad-viajes-jwt-secret-min-32-bytes",
        "internal.api.secret=test-confiabilidad-viajes-internal-secret-32b",
        "usuarios.service.uri=http://127.0.0.1:1",
        "vehiculos.service.uri=http://127.0.0.1:1",
        "spring.datasource.url=jdbc:h2:mem:confiabilidadviajes;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureMockMvc
class ConfiabilidadViajesTest {

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrasladoService trasladoService;
    @Autowired private EdicionIdempotenteService edicionIdempotente;
    @Autowired private PlatformTransactionManager txManager;

    @BeforeEach
    void prepararEstados() {
        for (String codigo : List.of("PENDIENTE", "ASIGNADO", "EN_CURSO", "FINALIZADO", "CANCELADO")) {
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM estados_traslado WHERE codigo_estado = ?", Integer.class, codigo);
            if (count == null || count == 0) {
                jdbc.update("INSERT INTO estados_traslado (codigo_estado) VALUES (?)", codigo);
            }
        }
    }

    @Test
    void expiracionEnEdicionPersisteSinRollback() {
        OffsetDateTime inicio = OffsetDateTime.now(ZoneOffset.UTC).plusDays(2);
        Traslado traslado = trasladoService.crear(new TrasladoRequest(
                new UbicacionRequest(1L, "Origen edicion exp", null, null),
                new UbicacionRequest(2L, "Destino edicion exp", null, null),
                inicio,
                inicio.plusHours(1),
                "LA101",
                Set.of(10L)), 7L);

        String clave = "edicion-exp-" + UUID.randomUUID();
        EditarTrasladoRequest req = new EditarTrasladoRequest(
                new UbicacionRequest(1L, "Origen actualizado", null, null),
                new UbicacionRequest(2L, "Destino actualizado", null, null),
                inicio.plusHours(2),
                inicio.plusHours(3),
                "LA202",
                "Cambio operacional");

        var resultado = edicionIdempotente.editar(
                clave, 7L, "sesion-1", traslado.getId(), req, OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(10));
        assertEquals(200, resultado.codigo());
        assertEquals("COMPLETADA", jdbc.queryForObject(
                "SELECT estado_operacion FROM operaciones_traslados WHERE clave = ?", String.class, clave));

        jdbc.update("UPDATE operaciones_traslados SET expira_en = ? WHERE clave = ?",
                OffsetDateTime.now(ZoneOffset.UTC).minusDays(1), clave);

        var expirado = edicionIdempotente.editar(
                clave, 7L, "sesion-1", traslado.getId(), req, OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(10));
        assertEquals(409, expirado.codigo());
        assertTrue(expirado.cuerpo().contains("Clave de idempotencia expirada"));
        assertEquals("EXPIRADA", jdbc.queryForObject(
                "SELECT estado_operacion FROM operaciones_traslados WHERE clave = ?", String.class, clave));
        assertNull(jdbc.queryForObject(
                "SELECT respuesta_json FROM operaciones_traslados WHERE clave = ?", String.class, clave));
    }

    @Test
    void motivoConMetadatosConcatenadosCabeEn700CaracteresYValidaLimiteFinal() {
        OffsetDateTime inicio = OffsetDateTime.now(ZoneOffset.UTC).plusDays(3);
        Traslado traslado = trasladoService.crear(new TrasladoRequest(
                new UbicacionRequest(1L, "Origen motivo largo", null, null),
                new UbicacionRequest(2L, "Destino motivo largo", null, null),
                inicio,
                inicio.plusHours(1),
                null,
                Set.of(20L)), 7L);

        String motivo500 = "m".repeat(500);
        trasladoService.editar(traslado.getId(), new EditarTrasladoRequest(
                new UbicacionRequest(1L, "Origen motivo editado", null, null),
                new UbicacionRequest(2L, "Destino motivo editado", null, null),
                inicio.plusHours(1),
                inicio.plusHours(2),
                null,
                motivo500), 7L);

        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.executeWithoutResult(status -> {
            trasladoService.asignar(traslado.getId(), new AsignacionRequest(1001L, 2001L, null), 7L, null, null);
            trasladoService.asignar(traslado.getId(), new AsignacionRequest(1002L, 2002L, motivo500), 7L, null, null);
        });

        List<String> motivos = jdbc.queryForList(
                "SELECT motivo FROM historial_estados WHERE traslado_id = ? AND motivo IS NOT NULL ORDER BY id_historial",
                String.class, traslado.getId());
        assertTrue(motivos.stream().anyMatch(m -> m.startsWith("Edicion de ruta y horario: ") && m.length() == 527));
        assertTrue(motivos.stream().anyMatch(m -> m.startsWith("Reasignacion: ") && m.length() > 540 && m.length() <= 700));

        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> MotivoValidacion.validarPersistido("x".repeat(701))).getStatusCode().value());
    }

    @Test
    void exponeHealthYCabecerasDeSeguridadYErroresJson() throws Exception {
        for (String endpoint : List.of("/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness")) {
            mvc.perform(get(endpoint))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"))
                    .andExpect(jsonPath("$.components").doesNotExist())
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                    .andExpect(header().string("X-Frame-Options", "DENY"))
                    .andExpect(header().string("Referrer-Policy", "no-referrer"))
                    .andExpect(header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"));
        }

        mvc.perform(get("/actuator/env"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.error").value("No autorizado"));

        mvc.perform(get("/api/traslados"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(jsonPath("$.error").value("No autorizado"));
    }
}
