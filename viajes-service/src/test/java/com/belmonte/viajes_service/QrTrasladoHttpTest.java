package com.belmonte.viajes_service;

import com.belmonte.viajes_service.service.QrSigningKeyManager;
import com.belmonte.viajes_service.service.QrTrasladoService;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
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
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class QrTrasladoHttpTest {

    private static final String JWT_SECRET = "test-qr-http-jwt-secret-not-for-deployment";
    private static final String INTERNAL_SECRET = "test-qr-http-internal-secret-minimum-32-bytes";
    private static final KeyPair ACTIVE_KEY_PAIR = QrSigningKeyManager.generateEphemeralP256KeyPair();
    private static final KeyPair PREVIOUS_KEY_PAIR = QrSigningKeyManager.generateEphemeralP256KeyPair();
    private static final HttpServer MOCK_UPSTREAM = startMockUpstream();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper json;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        String activePrivatePem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getEncoder().encodeToString(ACTIVE_KEY_PAIR.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----";
        String previousPublicEntry = "belmonte-qr-v0=" + Base64.getEncoder().encodeToString(
                PREVIOUS_KEY_PAIR.getPublic().getEncoded());

        registry.add("jwt.secret", () -> JWT_SECRET);
        registry.add("internal.api.secret", () -> INTERNAL_SECRET);
        registry.add("usuarios.service.uri", () -> "http://127.0.0.1:" + MOCK_UPSTREAM.getAddress().getPort());
        registry.add("vehiculos.service.uri", () -> "http://127.0.0.1:" + MOCK_UPSTREAM.getAddress().getPort());
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:qrhttptest;DB_CLOSE_DELAY=-1");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        registry.add("qr.signing.kid", () -> "belmonte-qr-v1");
        registry.add("qr.signing.private-key-pem", () -> activePrivatePem);
        registry.add("qr.signing.previous-public-keys", () -> previousPublicEntry);
        registry.add("qr.signing.require-configured-key", () -> "true");
        registry.add("qr.signing.ttl-seconds", () -> "900");
    }

    @AfterAll
    static void stopUpstream() {
        MOCK_UPSTREAM.stop(0);
    }

    @BeforeEach
    void seedStates() {
        jdbc.update("MERGE INTO estados_traslado (codigo_estado) KEY (codigo_estado) VALUES ('PENDIENTE')");
        jdbc.update("MERGE INTO estados_traslado (codigo_estado) KEY (codigo_estado) VALUES ('ASIGNADO')");
        jdbc.update("MERGE INTO estados_traslado (codigo_estado) KEY (codigo_estado) VALUES ('CANCELADO')");
        jdbc.update("MERGE INTO estados_traslado (codigo_estado) KEY (codigo_estado) VALUES ('EN_CURSO')");
        jdbc.update("MERGE INTO estados_traslado (codigo_estado) KEY (codigo_estado) VALUES ('FINALIZADO')");
    }

    @Test
    void jwksEsPublicoYExponeClavesActivaYRotada() throws Exception {
        mvc.perform(get("/api/traslados/qr/keys"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("max-age=300")))
                .andExpect(jsonPath("$.keys", hasSize(2)))
                .andExpect(jsonPath("$.keys[0].kid").value("belmonte-qr-v1"))
                .andExpect(jsonPath("$.keys[0].kty").value("EC"))
                .andExpect(jsonPath("$.keys[0].crv").value("P-256"))
                .andExpect(jsonPath("$.keys[0].alg").value("ES256"))
                .andExpect(jsonPath("$.keys[0].use").value("sig"))
                .andExpect(jsonPath("$.keys[0].x").isNotEmpty())
                .andExpect(jsonPath("$.keys[0].y").isNotEmpty())
                .andExpect(jsonPath("$.keys[1].kid").value("belmonte-qr-v0"));
    }

    @Test
    void flujoCompletoDeEmisionPermisosVerificacionYCancelacion() throws Exception {
        String adminAuth = "Bearer " + jwt("activa", "ADMINISTRADOR", 1L);
        String solicitanteAuth = "Bearer " + jwt("activa", "SOLICITANTE", 7L);
        String conductorAuth = "Bearer " + jwt("activa", "CONDUCTOR", 20L);
        String ajenoAuth = "Bearer " + jwt("activa", "SOLICITANTE", 99L);

        long trasladoId = crearTraslado(solicitanteAuth);

        // Sin auth -> 401
        mvc.perform(post("/api/traslados/{id}/qr", trasladoId))
                .andExpect(status().isUnauthorized());

        // En estado PENDIENTE -> 409 Conflict
        mvc.perform(post("/api/traslados/{id}/qr", trasladoId)
                        .header("Authorization", adminAuth))
                .andExpect(status().isConflict());

        // Asignar traslado
        mvc.perform(put("/api/traslados/{id}/asignar", trasladoId)
                        .header("Authorization", adminAuth)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conductorId\":20,\"vehiculoId\":30}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("ASIGNADO"));

        // Usuario ajeno -> 403
        mvc.perform(post("/api/traslados/{id}/qr", trasladoId)
                        .header("Authorization", ajenoAuth))
                .andExpect(status().isForbidden());

        // Emisión válida como conductor asignado con Cache-Control: no-store
        String emittedJson = mvc.perform(post("/api/traslados/{id}/qr", trasladoId)
                        .header("Authorization", conductorAuth))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.trasladoId").value(trasladoId))
                .andExpect(jsonPath("$.conductorId").value(20))
                .andExpect(jsonPath("$.kid").value("belmonte-qr-v1"))
                .andExpect(jsonPath("$.ttlSeconds").value(900))
                .andExpect(jsonPath("$.schemaVersion").value(1))
                .andExpect(jsonPath("$.qrToken").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String qrToken = json.readTree(emittedJson).get("qrToken").asString();

        // Verificación online válida como solicitante creador
        mvc.perform(post("/api/traslados/{id}/qr/verificar", trasladoId)
                        .header("Authorization", solicitanteAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"" + qrToken + "\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.motivo").value(QrTrasladoService.MOTIVO_OK))
                .andExpect(jsonPath("$.trasladoId").value(trasladoId))
                .andExpect(jsonPath("$.estadoActual").value("ASIGNADO"))
                .andExpect(jsonPath("$.conductorId").value(20))
                .andExpect(jsonPath("$.vehiculoId").value(30));

        mvc.perform(post("/api/traslados/{id}/qr/verificar", trasladoId)
                        .header("Authorization", solicitanteAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"" + qrToken + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.estadoActual").value("ASIGNADO"));

        // Token firmado con clave previa (rotada) sigue siendo válido
        String tokenConClavePrevia = Jwts.builder()
                .header().type("belmonte-qr+jwt").keyId("belmonte-qr-v0").and()
                .issuer("belmonte-viajes-service")
                .audience().add("belmonte-qr-verifier").and()
                .subject("traslado:" + trasladoId)
                .id(UUID.randomUUID().toString())
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(300)))
                .claim("ver", 1)
                .claim("trasladoId", trasladoId)
                .claim("conductorId", 20L)
                .claim("usuarioId", 20L)
                .signWith(PREVIOUS_KEY_PAIR.getPrivate(), Jwts.SIG.ES256)
                .compact();
        mvc.perform(post("/api/traslados/{id}/qr/verificar", trasladoId)
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"" + tokenConClavePrevia + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.kid").value("belmonte-qr-v0"));

        // Firma alterada -> valid=false, FIRMA_INVALIDA
        String[] parts = qrToken.split("\\.");
        char alt = parts[2].charAt(0) == 'A' ? 'B' : 'A';
        String tampered = parts[0] + "." + parts[1] + "." + alt + parts[2].substring(1);
        mvc.perform(post("/api/traslados/{id}/qr/verificar", trasladoId)
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"" + tampered + "\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.motivo").value(QrTrasladoService.MOTIVO_FIRMA_INVALIDA));

        // Solicitud inválida (qrToken vacío) -> 400 con Cache-Control: no-store
        mvc.perform(post("/api/traslados/{id}/qr/verificar", trasladoId)
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));

        // Tras cancelar el traslado, el QR previamente emitido deja de ser válido online
        mvc.perform(post("/api/traslados/{id}/cancelar", trasladoId)
                        .header("Authorization", adminAuth)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"Cancelacion de prueba\"}"))
                .andExpect(status().isOk());

        mvc.perform(post("/api/traslados/{id}/qr/verificar", trasladoId)
                        .header("Authorization", adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"" + qrToken + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.motivo").value(QrTrasladoService.MOTIVO_ESTADO_TRASLADO_INVALIDO))
                .andExpect(jsonPath("$.estadoActual").value("CANCELADO"));
    }

    private long crearTraslado(String authorization) throws Exception {
        OffsetDateTime inicio = OffsetDateTime.now().plusDays(1).withHour(10).withMinute(0).withSecond(0).withNano(0);
        String body = """
                {"origen":{"comunaId":1,"direccion":"Origen QR"},
                 "destino":{"comunaId":2,"direccion":"Destino QR"},
                 "fechaHoraViaje":"%s",
                 "fechaHoraTerminoEstimado":"%s",
                 "pasajeroIds":[101]}
                """.formatted(inicio, inicio.plusHours(1));
        String created = mvc.perform(post("/api/traslados")
                        .header("Authorization", authorization)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(created).get("id").asLong();
    }

    private static String jwt(String sessionId, String role, long usuarioId) throws Exception {
        var key = Keys.hmacShaKeyFor(MessageDigest.getInstance("SHA-256")
                .digest(JWT_SECRET.getBytes(StandardCharsets.UTF_8)));
        return Jwts.builder()
                .subject("user-" + usuarioId + "@belmonte.invalid")
                .claim("usuarioId", usuarioId)
                .claim("sessionId", sessionId)
                .claim("roles", List.of(role))
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(key)
                .compact();
    }

    private static HttpServer startMockUpstream() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                String body;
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
                } else {
                    String id = path.substring(path.lastIndexOf('/') + 1);
                    body = "{\"vehiculoId\":" + id + ",\"activo\":true,\"capacidadPasajeros\":10}";
                }
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (var out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            });
            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException("No se pudo iniciar upstream de prueba", exception);
        }
    }
}
