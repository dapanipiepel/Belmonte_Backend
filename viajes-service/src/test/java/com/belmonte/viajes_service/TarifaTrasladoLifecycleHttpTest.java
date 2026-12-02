package com.belmonte.viajes_service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
class TarifaTrasladoLifecycleHttpTest {

    private static final String JWT_SECRET = "test-tarifa-lifecycle-jwt-secret-min-32-bytes-01";
    private static final String INTERNAL_SECRET = "test-tarifa-lifecycle-internal-min-32-bytes-01";
    private static final long ADMIN_ID = 1L;
    private static final long SOLICITANTE_ID = 7L;
    private static final long CONDUCTOR_ID = 20L;

    private static final Map<String, String> MOCK_WEBPAY_ORDERS = new ConcurrentHashMap<>();
    private static final Map<String, Long> MOCK_WEBPAY_AMOUNTS = new ConcurrentHashMap<>();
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
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:tarifalifecycletest;DB_CLOSE_DELAY=-1");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
    }

    @AfterAll
    static void stopServers() {
        MOCK_UPSTREAM.stop(0);
        MOCK_WEBPAY.stop(0);
    }

    @BeforeEach
    void setup() {
        MOCK_WEBPAY_ORDERS.clear();
        MOCK_WEBPAY_AMOUNTS.clear();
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
    void cicloCompletoRecalculaAlCrearAsignarEditarFinalizarYCobraConWebpay() throws Exception {
        String adminAuth = "Bearer " + jwt("ADMINISTRADOR", ADMIN_ID);
        String solicitanteAuth = "Bearer " + jwt("SOLICITANTE", SOLICITANTE_ID);
        String conductorAuth = "Bearer " + jwt("CONDUCTOR", CONDUCTOR_ID);

        OffsetDateTime inicio = OffsetDateTime.now().plusDays(2);
        OffsetDateTime termino = inicio.plusMinutes(40);

        // 1. Crear traslado con distanciaKm=15.00, duracionEstimadaMinutos=40, sin vehiculo asignado (ESTANDAR x1.00)
        // base 5000 + (15 * 900 = 13500) + (40 * 180 = 7200) = 25700 CLP
        String creadoJson = mvc.perform(post("/api/traslados")
                        .header(HttpHeaders.AUTHORIZATION, solicitanteAuth)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "origen": {"comunaId": 1, "direccion": "Aeropuerto SCL"},
                                  "destino": {"comunaId": 2, "direccion": "Hotel Las Condes"},
                                  "fechaHoraViaje": "%s",
                                  "fechaHoraTerminoEstimado": "%s",
                                  "numeroVuelo": "LA200",
                                  "pasajeroIds": [101, 102],
                                  "distanciaKm": 15.00,
                                  "duracionEstimadaMinutos": 40
                                }
                                """.formatted(inicio, termino)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.distanciaKm").value(15.00))
                .andExpect(jsonPath("$.duracionEstimadaMinutos").value(40))
                .andExpect(jsonPath("$.montoCalculado").value(25700))
                .andReturn().getResponse().getContentAsString();
        long trasladoId = json.readTree(creadoJson).get("id").asLong();

        // 2. Asignar vehiculo 50 (tipo VAN -> multiplicador 1.35): 25700 * 1.35 = 34695 CLP
        mvc.perform(put("/api/traslados/" + trasladoId + "/asignar")
                        .header(HttpHeaders.AUTHORIZATION, adminAuth)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conductorId\":" + CONDUCTOR_ID + ",\"vehiculoId\":50}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoriaVehiculo").value("VAN"))
                .andExpect(jsonPath("$.montoCalculado").value(34695));

        // 3. Editar ruta a distanciaKm=20.00 y duracionEstimadaMinutos=50 manteniendo VAN (x1.35)
        // base 5000 + (20 * 900 = 18000) + (50 * 180 = 9000) = 32000 * 1.35 = 43200 CLP
        mvc.perform(patch("/api/traslados/" + trasladoId + "/ruta")
                        .header(HttpHeaders.AUTHORIZATION, adminAuth)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "origen": {"comunaId": 1, "direccion": "Aeropuerto SCL Terminal 2"},
                                  "destino": {"comunaId": 2, "direccion": "Vitacura 4000"},
                                  "fechaHoraViaje": "%s",
                                  "fechaHoraTerminoEstimado": "%s",
                                  "numeroVuelo": "LA200",
                                  "motivo": "Ajuste de destino",
                                  "distanciaKm": 20.00,
                                  "duracionEstimadaMinutos": 50
                                }
                                """.formatted(inicio, inicio.plusMinutes(50))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.distanciaKm").value(20.00))
                .andExpect(jsonPath("$.duracionEstimadaMinutos").value(50))
                .andExpect(jsonPath("$.categoriaVehiculo").value("VAN"))
                .andExpect(jsonPath("$.montoCalculado").value(43200));

        // 4. Reasignar a vehiculo 60 (tipo MINIBUS -> multiplicador 1.60): 32000 * 1.60 = 51200 CLP
        mvc.perform(put("/api/traslados/" + trasladoId + "/asignar")
                        .header(HttpHeaders.AUTHORIZATION, adminAuth)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conductorId\":" + CONDUCTOR_ID + ",\"vehiculoId\":60,\"motivo\":\"Cambio a minibus\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoriaVehiculo").value("MINIBUS"))
                .andExpect(jsonPath("$.montoCalculado").value(51200));

        // 5. Pasar a EN_CURSO y luego FINALIZADO
        mvc.perform(patch("/api/traslados/" + trasladoId + "/estado")
                        .header(HttpHeaders.AUTHORIZATION, conductorAuth)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estado\":\"EN_CURSO\"}"))
                .andExpect(status().isOk());

        mvc.perform(patch("/api/traslados/" + trasladoId + "/estado")
                        .header(HttpHeaders.AUTHORIZATION, conductorAuth)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estado\":\"FINALIZADO\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("FINALIZADO"))
                .andExpect(jsonPath("$.montoCalculado").value(51200));

        // Verificar persistencia directa en tablas TRASLADOS y HISTORIAL_ESTADOS
        Long montoDb = jdbc.queryForObject(
                "SELECT monto_calculado FROM traslados WHERE id_traslado = ?", Long.class, trasladoId);
        assertEquals(51200L, montoDb);
        String estadoDb = jdbc.queryForObject("""
                SELECT e.codigo_estado
                FROM historial_estados h
                JOIN estados_traslado e ON e.id_estado = h.estado_id
                WHERE h.traslado_id = ?
                ORDER BY h.fecha_cambio DESC, h.id_historial DESC
                FETCH FIRST 1 ROWS ONLY
                """, String.class, trasladoId);
        assertEquals("FINALIZADO", estadoDb);

        // 6. Consultar detalle y confirmar que expone montoCalculado y datos de ruta
        mvc.perform(get("/api/traslados/" + trasladoId)
                        .header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("FINALIZADO"))
                .andExpect(jsonPath("$.distanciaKm").value(20.00))
                .andExpect(jsonPath("$.duracionEstimadaMinutos").value(50))
                .andExpect(jsonPath("$.categoriaVehiculo").value("MINIBUS"))
                .andExpect(jsonPath("$.montoCalculado").value(51200));

        // 7. Webpay rechaza monto arbitrario manual del admin -> 400
        mvc.perform(post("/api/pagos/webpay/iniciar")
                        .header(HttpHeaders.AUTHORIZATION, adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trasladoId\":" + trasladoId + ",\"monto\":9999}"))
                .andExpect(status().isBadRequest());

        // 8. Webpay inicia sin monto manual y cobra exactamente 51200 CLP
        String inicioPago = mvc.perform(post("/api/pagos/webpay/iniciar")
                        .header(HttpHeaders.AUTHORIZATION, adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trasladoId\":" + trasladoId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monto").value(51200.00))
                .andReturn().getResponse().getContentAsString();
        String tokenWs = json.readTree(inicioPago).get("token").asString();

        mvc.perform(post("/api/pagos/webpay/confirmar")
                        .header(HttpHeaders.AUTHORIZATION, adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trasladoId\":" + trasladoId + ",\"tokenWs\":\"" + tokenWs + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estadoPago").value("APROBADO"))
                .andExpect(jsonPath("$.monto").value(51200.00))
                .andExpect(jsonPath("$.numeroBoleta").isNotEmpty());
    }

    private String jwt(String rol, long usuarioId) throws Exception {
        byte[] keyBytes = MessageDigest.getInstance("SHA-256")
                .digest(JWT_SECRET.getBytes(StandardCharsets.UTF_8));
        Instant now = Instant.now();
        String sid = "sid-" + rol.toLowerCase() + "-" + usuarioId;
        return Jwts.builder()
                .subject("user-" + usuarioId + "@belmonte.cl")
                .claim("usuarioId", usuarioId)
                .claim("roles", java.util.List.of(rol))
                .claim("sessionId", sid)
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
                if (path.startsWith("/api/auth/sessions/")) {
                    body = "{\"active\":true}";
                } else if (path.startsWith("/internal/conductores/")) {
                    String id = path.substring(path.lastIndexOf('/') + 1);
                    body = "{\"usuarioId\":" + id + ",\"rol\":\"CONDUCTOR\",\"activo\":true}";
                } else if (path.startsWith("/internal/vehiculos/")) {
                    String id = path.substring(path.lastIndexOf('/') + 1);
                    String tipo = "60".equals(id) ? "MINIBUS" : "VAN";
                    body = "{\"vehiculoId\":" + id + ",\"activo\":true,\"capacidadPasajeros\":12,\"tipoVehiculo\":\"" + tipo + "\"}";
                } else if (path.startsWith("/internal/comunas/")) {
                    String id = path.substring(path.lastIndexOf('/') + 1);
                    body = "{\"idComuna\":" + id + "}";
                } else if (path.equals("/internal/pasajeros/validar")) {
                    body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                } else if (path.equals("/internal/pagos/autorizar-empresa")) {
                    body = "{\"autorizado\":true}";
                } else {
                    JsonNode ignored = mapper.createObjectNode();
                    body = ignored.toString();
                }
                byte[] data = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, data.length);
                exchange.getResponseBody().write(data);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static HttpServer startMockWebpay() {
        try {
            ObjectMapper mapper = new ObjectMapper();
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/rswebpaytransaction/api/webpay/v1.2/transactions", exchange -> {
                String method = exchange.getRequestMethod();
                String path = exchange.getRequestURI().getPath();
                String body;
                if ("POST".equals(method)) {
                    JsonNode req = mapper.readTree(exchange.getRequestBody().readAllBytes());
                    String token = "tok-" + UUID.randomUUID().toString().replace("-", "");
                    MOCK_WEBPAY_ORDERS.put(token, req.get("buy_order").asString());
                    MOCK_WEBPAY_AMOUNTS.put(token, req.get("amount").asLong());
                    body = "{\"token\":\"" + token + "\",\"url\":\"https://webpay3gint.transbank.cl/webpayserver/initTransaction\"}";
                } else {
                    String token = path.substring(path.lastIndexOf('/') + 1);
                    String buyOrder = MOCK_WEBPAY_ORDERS.get(token);
                    long amount = MOCK_WEBPAY_AMOUNTS.get(token);
                    body = "{\"status\":\"AUTHORIZED\",\"response_code\":0,\"amount\":" + amount + ",\"buy_order\":\"" + buyOrder + "\"}";
                }
                byte[] data = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, data.length);
                exchange.getResponseBody().write(data);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
