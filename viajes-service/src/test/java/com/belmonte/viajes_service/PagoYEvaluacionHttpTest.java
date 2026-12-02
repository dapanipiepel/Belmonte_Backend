package com.belmonte.viajes_service;

import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class PagoYEvaluacionHttpTest {

    private static final String JWT_SECRET = "test-pagos-eval-jwt-secret-minimum-32-bytes-01";
    private static final String INTERNAL_SECRET = "test-pagos-eval-internal-secret-minimum-32-bytes-01";
    private static final long ADMIN_EMPRESA_OK_ID = 1L;
    private static final long ADMIN_OTRA_EMPRESA_ID = 2L;
    private static final long SOLICITANTE_ID = 7L;
    private static final long OTRO_SOLICITANTE_ID = 8L;
    private static final long CONDUCTOR_ID = 20L;

    private static final Map<String, MockTx> MOCK_TRANSACTIONS = new ConcurrentHashMap<>();
    private static final HttpServer MOCK_UPSTREAM = startMockUpstream();
    private static final HttpServer MOCK_WEBPAY = startMockWebpay();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper json;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("jwt.secret", () -> JWT_SECRET);
        registry.add("internal.api.secret", () -> INTERNAL_SECRET);
        registry.add("usuarios.service.uri", () -> "http://127.0.0.1:" + MOCK_UPSTREAM.getAddress().getPort());
        registry.add("vehiculos.service.uri", () -> "http://127.0.0.1:" + MOCK_UPSTREAM.getAddress().getPort());
        registry.add("webpay.base-url", () -> "http://127.0.0.1:" + MOCK_WEBPAY.getAddress().getPort());
        registry.add("webpay.commerce-code", () -> "597055555532");
        registry.add("webpay.api-key", () -> "579B532A7440BB0C9079DED94D31EA1615BACEB56610332264630D42D0A36B1C");
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:pagoyevalhttptest;DB_CLOSE_DELAY=-1");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
    }

    @AfterAll
    static void stopServers() {
        MOCK_UPSTREAM.stop(0);
        MOCK_WEBPAY.stop(0);
    }

    @BeforeEach
    void seedCatalogs() {
        MOCK_TRANSACTIONS.clear();
        jdbc.update("DELETE FROM evaluaciones");
        jdbc.update("DELETE FROM pagos");
        jdbc.update("DELETE FROM historial_estados");
        jdbc.update("DELETE FROM traslados_pasajeros");
        jdbc.update("DELETE FROM traslados");
        jdbc.update("DELETE FROM ubicaciones");

        jdbc.update("MERGE INTO estados_traslado (codigo_estado) KEY (codigo_estado) VALUES ('PENDIENTE')");
        jdbc.update("MERGE INTO estados_traslado (codigo_estado) KEY (codigo_estado) VALUES ('ASIGNADO')");
        jdbc.update("MERGE INTO estados_traslado (codigo_estado) KEY (codigo_estado) VALUES ('EN_CURSO')");
        jdbc.update("MERGE INTO estados_traslado (codigo_estado) KEY (codigo_estado) VALUES ('FINALIZADO')");
        jdbc.update("MERGE INTO estados_traslado (codigo_estado) KEY (codigo_estado) VALUES ('CANCELADO')");

        jdbc.update("MERGE INTO metodos_pago (codigo_metodo, descripcion) KEY (codigo_metodo) VALUES ('WEBPAY', 'Transbank Webpay Plus')");
        jdbc.update("MERGE INTO estados_pago (codigo_estado, descripcion) KEY (codigo_estado) VALUES ('APROBADO', 'Pago aprobado')");
        jdbc.update("MERGE INTO estados_pago (codigo_estado, descripcion) KEY (codigo_estado) VALUES ('RECHAZADO', 'Pago rechazado')");
    }

    @Test
    void cu13FlujoCompletoWebpayAutorizacionPrivacidadBancariaRechazoYDuplicidad() throws Exception {
        String adminOkAuth = "Bearer " + jwt("activa", "ADMINISTRADOR", ADMIN_EMPRESA_OK_ID);
        String adminOtraEmpresaAuth = "Bearer " + jwt("activa", "ADMINISTRADOR", ADMIN_OTRA_EMPRESA_ID);
        String solicitanteAuth = "Bearer " + jwt("activa", "SOLICITANTE", SOLICITANTE_ID);
        String conductorAuth = "Bearer " + jwt("activa", "CONDUCTOR", CONDUCTOR_ID);

        long trasladoId = crearTraslado(solicitanteAuth, 2);

        // 1. Sin autenticacion -> 401
        mvc.perform(post("/api/pagos/webpay/iniciar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trasladoId\":" + trasladoId + ",\"monto\":25000}"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        // 2. Roles no administradores -> 403
        mvc.perform(post("/api/pagos/webpay/iniciar")
                        .header(HttpHeaders.AUTHORIZATION, solicitanteAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trasladoId\":" + trasladoId + ",\"monto\":25000}"))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        mvc.perform(post("/api/pagos/webpay/confirmar")
                        .header(HttpHeaders.AUTHORIZATION, conductorAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trasladoId\":" + trasladoId + ",\"tokenWs\":\"tok\"}"))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        // 3. Administrador de otra empresa -> 403
        mvc.perform(post("/api/pagos/webpay/iniciar")
                        .header(HttpHeaders.AUTHORIZATION, adminOtraEmpresaAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trasladoId\":" + trasladoId + ",\"monto\":25000}"))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        // 4. Traslado inexistente -> 404
        mvc.perform(post("/api/pagos/webpay/iniciar")
                        .header(HttpHeaders.AUTHORIZATION, adminOkAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trasladoId\":999999,\"monto\":25000}"))
                .andExpect(status().isNotFound())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        // 4b. Monto arbitrario ingresado a mano por administrador -> 400
        mvc.perform(post("/api/pagos/webpay/iniciar")
                        .header(HttpHeaders.AUTHORIZATION, adminOkAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trasladoId\":" + trasladoId + ",\"monto\":1000.00}"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        // 5. Iniciar Webpay por administrador de la empresa sin monto manual -> 200 usando montoCalculado (24800)
        String inicioJson = mvc.perform(post("/api/pagos/webpay/iniciar")
                        .header(HttpHeaders.AUTHORIZATION, adminOkAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trasladoId\":" + trasladoId + "}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.trasladoId").value(trasladoId))
                .andExpect(jsonPath("$.monto").value(24800.00))
                .andExpect(jsonPath("$.url").isNotEmpty())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.ambiente").value("INTEGRACION"))
                .andReturn().getResponse().getContentAsString();
        String tokenRechazado = json.readTree(inicioJson).get("token").asString();
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM pagos", Integer.class));

        // 6. Confirmar pago RECHAZADO -> registra RECHAZADO sin boleta
        MOCK_TRANSACTIONS.computeIfPresent(tokenRechazado,
                (k, v) -> new MockTx(v.buyOrder(), v.amount(), false));
        mvc.perform(post("/api/pagos/webpay/confirmar")
                        .header(HttpHeaders.AUTHORIZATION, adminOkAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trasladoId\":" + trasladoId + ",\"tokenWs\":\"" + tokenRechazado + "\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.trasladoId").value(trasladoId))
                .andExpect(jsonPath("$.metodoPago").value("WEBPAY"))
                .andExpect(jsonPath("$.estadoPago").value("RECHAZADO"))
                .andExpect(jsonPath("$.numeroBoleta").doesNotExist());

        // 7. Cancelacion explicita por usuario en Webpay -> registra RECHAZADO sin boleta usando montoCalculado
        mvc.perform(post("/api/pagos/webpay/confirmar")
                        .header(HttpHeaders.AUTHORIZATION, adminOkAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trasladoId\":" + trasladoId + ",\"cancelado\":true}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.estadoPago").value("RECHAZADO"))
                .andExpect(jsonPath("$.monto").value(24800.00))
                .andExpect(jsonPath("$.numeroBoleta").doesNotExist());

        // 8. Reintentar iniciar (retrocompatible enviando monto coincidente) y confirmar APROBADO -> persiste APROBADO y genera numeroBoleta unico
        String inicioOkJson = mvc.perform(post("/api/pagos/webpay/iniciar")
                        .header(HttpHeaders.AUTHORIZATION, adminOkAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trasladoId\":" + trasladoId + ",\"monto\":24800.00}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String tokenAprobado = json.readTree(inicioOkJson).get("token").asString();

        mvc.perform(post("/api/pagos/webpay/confirmar")
                        .header(HttpHeaders.AUTHORIZATION, adminOkAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trasladoId\":" + trasladoId + ",\"tokenWs\":\"" + tokenAprobado + "\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.pagoId").isNumber())
                .andExpect(jsonPath("$.trasladoId").value(trasladoId))
                .andExpect(jsonPath("$.monto").value(24800.00))
                .andExpect(jsonPath("$.metodoPago").value("WEBPAY"))
                .andExpect(jsonPath("$.estadoPago").value("APROBADO"))
                .andExpect(jsonPath("$.numeroBoleta", startsWith("BOL-")))
                .andExpect(jsonPath("$.fechaPago").isNotEmpty());

        // 9. Verificar privacidad bancaria: tabla PAGOS NO tiene columnas de token ni codigo_autorizacion
        List<String> columnasPagos = jdbc.queryForList(
                "SELECT LOWER(COLUMN_NAME) FROM INFORMATION_SCHEMA.COLUMNS WHERE LOWER(TABLE_NAME) = 'pagos'",
                String.class);
        assertFalse(columnasPagos.stream().anyMatch(c -> c.contains("token") || c.contains("autorizacion")),
                "La tabla pagos no debe almacenar token ni codigo_autorizacion: " + columnasPagos);

        // 10. Duplicidad: intento de iniciar o confirmar nuevamente cuando ya hay pago APROBADO -> 409
        mvc.perform(post("/api/pagos/webpay/iniciar")
                        .header(HttpHeaders.AUTHORIZATION, adminOkAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trasladoId\":" + trasladoId + ",\"monto\":25000.00}"))
                .andExpect(status().isConflict())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        mvc.perform(post("/api/pagos/webpay/confirmar")
                        .header(HttpHeaders.AUTHORIZATION, adminOkAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trasladoId\":" + trasladoId + ",\"tokenWs\":\"" + tokenAprobado + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        // 11. Traslado cancelado no es elegible para pago -> 409
        long trasladoCanceladoId = crearTraslado(solicitanteAuth, 5);
        mvc.perform(post("/api/traslados/" + trasladoCanceladoId + "/cancelar")
                        .header(HttpHeaders.AUTHORIZATION, adminOkAuth)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"Cancelacion de prueba\"}"))
                .andExpect(status().isOk());

        mvc.perform(post("/api/pagos/webpay/iniciar")
                        .header(HttpHeaders.AUTHORIZATION, adminOkAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trasladoId\":" + trasladoCanceladoId + ",\"monto\":25000.00}"))
                .andExpect(status().isConflict())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
    }

    @Test
    void cu14EvaluacionTrasladoFinalizadoBloqueosYActualizacionPromedioConductor() throws Exception {
        String adminAuth = "Bearer " + jwt("activa", "ADMINISTRADOR", ADMIN_EMPRESA_OK_ID);
        String solicitanteAuth = "Bearer " + jwt("activa", "SOLICITANTE", SOLICITANTE_ID);
        String otroSolicitanteAuth = "Bearer " + jwt("activa", "SOLICITANTE", OTRO_SOLICITANTE_ID);
        String conductorAuth = "Bearer " + jwt("activa", "CONDUCTOR", CONDUCTOR_ID);

        long traslado1 = crearTraslado(solicitanteAuth, 2);

        // 1. Bloqueo si no esta FINALIZADO (PENDIENTE) -> 409
        mvc.perform(post("/api/traslados/" + traslado1 + "/evaluar")
                        .header(HttpHeaders.AUTHORIZATION, solicitanteAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"calificacion\":5,\"comentario\":\"Muy bueno\"}"))
                .andExpect(status().isConflict())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        // Asignar y llevar a EN_CURSO -> sigue bloqueado (409)
        asignarTraslado(adminAuth, traslado1, CONDUCTOR_ID, 50L);
        cambiarEstado(conductorAuth, traslado1, "EN_CURSO");
        mvc.perform(post("/api/traslados/" + traslado1 + "/evaluar")
                        .header(HttpHeaders.AUTHORIZATION, solicitanteAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"calificacion\":5}"))
                .andExpect(status().isConflict());

        // Finalizar traslado 1
        cambiarEstado(conductorAuth, traslado1, "FINALIZADO");

        // 2. Usuario no autorizado (conductor u otro solicitante) -> 403
        mvc.perform(post("/api/traslados/" + traslado1 + "/evaluar")
                        .header(HttpHeaders.AUTHORIZATION, conductorAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"calificacion\":5}"))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        mvc.perform(post("/api/traslados/" + traslado1 + "/evaluar")
                        .header(HttpHeaders.AUTHORIZATION, otroSolicitanteAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"calificacion\":5}"))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        // 3. Calificacion fuera de rango 1..5 -> 400
        mvc.perform(post("/api/traslados/" + traslado1 + "/evaluar")
                        .header(HttpHeaders.AUTHORIZATION, solicitanteAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"calificacion\":6}"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        // 4. Evaluacion valida en estado FINALIZADO -> 201 Created con promedio = 5.0
        mvc.perform(post("/api/traslados/" + traslado1 + "/evaluar")
                        .header(HttpHeaders.AUTHORIZATION, solicitanteAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"calificacion\":5,\"comentario\":\"Excelente servicio y puntualidad\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.trasladoId").value(traslado1))
                .andExpect(jsonPath("$.conductorId").value(CONDUCTOR_ID))
                .andExpect(jsonPath("$.calificacion").value(5))
                .andExpect(jsonPath("$.comentario").value("Excelente servicio y puntualidad"))
                .andExpect(jsonPath("$.promedioCalificacionConductor").value(5.0))
                .andExpect(jsonPath("$.totalEvaluacionesConductor").value(1));

        // 5. Bloqueo de evaluacion duplicada para el mismo traslado -> 409
        mvc.perform(post("/api/traslados/" + traslado1 + "/evaluar")
                        .header(HttpHeaders.AUTHORIZATION, solicitanteAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"calificacion\":4,\"comentario\":\"Intento duplicado\"}"))
                .andExpect(status().isConflict())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        // 6. Segundo traslado finalizado del mismo conductor evaluado con 4 -> promedio 4.5 (total 2)
        long traslado2 = crearTraslado(solicitanteAuth, 6);
        asignarTraslado(adminAuth, traslado2, CONDUCTOR_ID, 50L);
        cambiarEstado(conductorAuth, traslado2, "EN_CURSO");
        cambiarEstado(conductorAuth, traslado2, "FINALIZADO");

        mvc.perform(post("/api/traslados/" + traslado2 + "/evaluar")
                        .header(HttpHeaders.AUTHORIZATION, solicitanteAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"calificacion\":4}"))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.comentario").doesNotExist())
                .andExpect(jsonPath("$.promedioCalificacionConductor").value(4.5))
                .andExpect(jsonPath("$.totalEvaluacionesConductor").value(2));

        // 7. Promedio actualizado expuesto en detalle del traslado y en consulta del conductor
        mvc.perform(get("/api/traslados/" + traslado2)
                        .header(HttpHeaders.AUTHORIZATION, solicitanteAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.promedioCalificacionConductor").value(4.5))
                .andExpect(jsonPath("$.totalEvaluacionesConductor").value(2));

        mvc.perform(get("/api/traslados/conductores/" + CONDUCTOR_ID + "/calificacion")
                        .header(HttpHeaders.AUTHORIZATION, solicitanteAuth))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.conductorId").value(CONDUCTOR_ID))
                .andExpect(jsonPath("$.promedioCalificacion").value(4.5))
                .andExpect(jsonPath("$.totalEvaluaciones").value(2));

        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM evaluaciones", Integer.class));
        assertTrue(jdbc.queryForObject("SELECT AVG(CAST(calificacion AS DOUBLE)) FROM evaluaciones", Double.class) == 4.5);
    }

    private long crearTraslado(String auth, int hoursAhead) throws Exception {
        OffsetDateTime inicio = OffsetDateTime.now().plusHours(hoursAhead);
        OffsetDateTime termino = inicio.plusHours(1);
        String body = """
                {
                  "origen": {"comunaId": 1, "direccion": "Av. Providencia 100"},
                  "destino": {"comunaId": 2, "direccion": "Aeropuerto Arturo Merino Benitez"},
                  "fechaHoraViaje": "%s",
                  "fechaHoraTerminoEstimado": "%s",
                  "pasajeroIds": [101]
                }
                """.formatted(inicio, termino);
        String created = mvc.perform(post("/api/traslados")
                        .header(HttpHeaders.AUTHORIZATION, auth)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(created).get("id").asLong();
    }

    private void asignarTraslado(String adminAuth, long trasladoId, long conductorId, long vehiculoId) throws Exception {
        mvc.perform(put("/api/traslados/" + trasladoId + "/asignar")
                        .header(HttpHeaders.AUTHORIZATION, adminAuth)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conductorId\":" + conductorId + ",\"vehiculoId\":" + vehiculoId + "}"))
                .andExpect(status().isOk());
    }

    private void cambiarEstado(String conductorAuth, long trasladoId, String estado) throws Exception {
        mvc.perform(patch("/api/traslados/" + trasladoId + "/estado")
                        .header(HttpHeaders.AUTHORIZATION, conductorAuth)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estado\":\"" + estado + "\"}"))
                .andExpect(status().isOk());
    }

    private String jwt(String sessionId, String role, Long usuarioId) throws Exception {
        byte[] keyBytes = MessageDigest.getInstance("SHA-256")
                .digest(JWT_SECRET.getBytes(StandardCharsets.UTF_8));
        Instant now = Instant.now();
        return Jwts.builder()
                .subject("user-" + usuarioId + "@belmonte.cl")
                .claim("usuarioId", usuarioId)
                .claim("roles", List.of(role))
                .claim("sessionId", sessionId)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(keyBytes))
                .compact();
    }

    private static HttpServer startMockUpstream() {
        try {
            ObjectMapper mapper = new ObjectMapper();
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                String body;
                int status = 200;
                if (path.startsWith("/api/auth/sessions/")) {
                    body = "{\"active\":true}";
                } else if (path.startsWith("/internal/conductores/")) {
                    String id = path.substring(path.lastIndexOf('/') + 1);
                    body = "{\"usuarioId\":" + id + ",\"rol\":\"CONDUCTOR\",\"activo\":true}";
                } else if (path.startsWith("/internal/comunas/")) {
                    String id = path.substring(path.lastIndexOf('/') + 1);
                    body = "{\"idComuna\":" + id + "}";
                } else if (path.equals("/internal/pasajeros/validar")) {
                    body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                } else if (path.equals("/internal/pagos/autorizar-empresa")) {
                    String reqBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                    JsonNode node = mapper.readTree(reqBody);
                    long uid = node.get("usuarioId").asLong();
                    boolean ok = uid == ADMIN_EMPRESA_OK_ID;
                    body = ok
                            ? "{\"autorizado\":true,\"empresaId\":10,\"motivo\":\"OK\"}"
                            : "{\"autorizado\":false,\"empresaId\":20,\"motivo\":\"El traslado no corresponde a la empresa del administrador\"}";
                } else if (path.startsWith("/internal/vehiculos/")) {
                    String id = path.substring(path.lastIndexOf('/') + 1);
                    body = "{\"vehiculoId\":" + id + ",\"activo\":true,\"capacidadPasajeros\":10}";
                } else {
                    status = 404;
                    body = "{\"error\":\"not found\"}";
                }
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                try (var os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static HttpServer startMockWebpay() {
        try {
            ObjectMapper mapper = new ObjectMapper();
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/rswebpaytransaction/api/webpay/v1.2/transactions", exchange -> {
                String method = exchange.getRequestMethod();
                String path = exchange.getRequestURI().getPath();
                int status = 200;
                String responseBody;
                if ("POST".equals(method)) {
                    String reqBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                    JsonNode req = mapper.readTree(reqBody);
                    String token = "tbk-sandbox-" + UUID.randomUUID().toString().replace("-", "");
                    MOCK_TRANSACTIONS.put(token, new MockTx(
                            req.get("buy_order").asString(),
                            req.get("amount").decimalValue(),
                            true));
                    responseBody = mapper.writeValueAsString(Map.of(
                            "token", token,
                            "url", "https://webpay3gint.transbank.cl/webpayserver/initTransaction"));
                } else if ("PUT".equals(method)) {
                    String token = path.substring(path.lastIndexOf('/') + 1);
                    MockTx tx = MOCK_TRANSACTIONS.get(token);
                    if (tx == null) {
                        status = 422;
                        responseBody = "{\"error_message\":\"Invalid token\"}";
                    } else {
                        responseBody = mapper.writeValueAsString(Map.of(
                                "vci", tx.approved() ? "TSY" : "TSN",
                                "amount", tx.amount(),
                                "status", tx.approved() ? "AUTHORIZED" : "FAILED",
                                "buy_order", tx.buyOrder(),
                                "session_id", "mock-session",
                                "authorization_code", tx.approved() ? "AUTH-998877" : "000000",
                                "response_code", tx.approved() ? 0 : -1));
                    }
                } else {
                    status = 405;
                    responseBody = "{}";
                }
                byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                try (var os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private record MockTx(String buyOrder, java.math.BigDecimal amount, boolean approved) {}
}
