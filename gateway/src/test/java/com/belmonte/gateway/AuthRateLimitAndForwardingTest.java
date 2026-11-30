package com.belmonte.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "belmonte.gateway.auth-rate-limit.enabled=true",
            "belmonte.gateway.auth-rate-limit.max-requests-per-minute=3",
            "belmonte.gateway.auth-rate-limit.max-origins=100"
        })
class AuthRateLimitAndForwardingTest {

    private static final HttpServer usuarios = startUpstream();
    private static final HttpServer vehiculos = startUpstream();
    private static final HttpServer viajes = startUpstream();

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void routes(DynamicPropertyRegistry registry) {
        registry.add("USUARIOS_SERVICE_URI", () -> "http://127.0.0.1:" + usuarios.getAddress().getPort());
        registry.add("VEHICULOS_SERVICE_URI", () -> "http://127.0.0.1:" + vehiculos.getAddress().getPort());
        registry.add("VIAJES_SERVICE_URI", () -> "http://127.0.0.1:" + viajes.getAddress().getPort());
    }

    @AfterAll
    static void stopUpstreams() {
        usuarios.stop(0);
        vehiculos.stop(0);
        viajes.stop(0);
    }

    @Test
    void propagatesXForwardedForAndRateLimitsSensitiveAuthRoutesPerClientIp() throws Exception {
        HttpClient client = HttpClient.newHttpClient();

        // Cliente A: 3 intentos permitidos y X-Forwarded-For propagado al upstream
        for (int i = 0; i < 3; i++) {
            HttpRequest req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/auth/login"))
                    .header("Content-Type", "application/json")
                    .header("X-Forwarded-For", "198.51.100.10")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"a@b.cl\",\"password\":\"ClaveSegura1\"}"))
                    .build();
            HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, resp.statusCode());
            String forwarded = resp.headers().firstValue("X-Upstream-XFF").orElse(null);
            assertNotNull(forwarded);
            assertTrue(forwarded.contains("198.51.100.10"), "Expected X-Upstream-XFF to contain 198.51.100.10 but was: '" + forwarded + "'");
        }

        // 4to intento del Cliente A en /api/auth/login -> 429 Too Many Requests con Cache-Control: no-store
        HttpRequest blocked = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/auth/login"))
                .header("Content-Type", "application/json")
                .header("X-Forwarded-For", "198.51.100.10")
                .POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"a@b.cl\",\"password\":\"ClaveSegura1\"}"))
                .build();
        HttpResponse<String> blockedResp = client.send(blocked, HttpResponse.BodyHandlers.ofString());
        assertEquals(429, blockedResp.statusCode());
        assertEquals("no-store", blockedResp.headers().firstValue("Cache-Control").orElse(""));
        assertTrue(blockedResp.body().contains("Limite de solicitudes alcanzado"));

        // Cliente B con distinta IP no resulta bloqueado
        HttpRequest clientB = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/auth/login"))
                .header("Content-Type", "application/json")
                .header("X-Forwarded-For", "198.51.100.20")
                .POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"b@b.cl\",\"password\":\"ClaveSegura1\"}"))
                .build();
        HttpResponse<String> respB = client.send(clientB, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, respB.statusCode());
        assertTrue(respB.headers().firstValue("X-Upstream-XFF").orElse("").contains("198.51.100.20"));

        // Rutas no sensibles del mismo Cliente A siguen pasando sin 429
        HttpRequest nonAuth = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/comunas"))
                .header("X-Forwarded-For", "198.51.100.10")
                .GET()
                .build();
        assertEquals(200, client.send(nonAuth, HttpResponse.BodyHandlers.ofString()).statusCode());

        // Sin X-Forwarded-For entrante, el gateway propaga la IP TCP real (127.0.0.1)
        HttpRequest direct = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/comunas"))
                .GET()
                .build();
        HttpResponse<String> directResp = client.send(direct, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, directResp.statusCode());
        assertEquals("127.0.0.1", directResp.headers().firstValue("X-Upstream-XFF").orElse(""));
    }

    @Test
    void untrustedPeerCannotSpoofXForwardedForInGateway() {
        TrustedProxyResolver resolver = new TrustedProxyResolver("127.0.0.1/32,10.0.0.0/8");
        TrustedForwardedHeadersFilter filter = new TrustedForwardedHeadersFilter(resolver);

        MockServerHttpRequest spoofedRequest = MockServerHttpRequest.post("http://api.belmonte.cl/api/auth/login")
                .remoteAddress(new InetSocketAddress("203.0.113.5", 54321))
                .header("X-Forwarded-For", "198.51.100.99")
                .header("Forwarded", "for=198.51.100.99")
                .header("X-Forwarded-Proto", "https")
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(spoofedRequest);

        assertEquals("203.0.113.5", resolver.resolveClientIp(spoofedRequest));
        HttpHeaders out = filter.filter(spoofedRequest.getHeaders(), exchange);
        assertEquals("203.0.113.5", out.getFirst("X-Forwarded-For"));
        assertEquals("http", out.getFirst("X-Forwarded-Proto"));
        assertEquals(null, out.getFirst("Forwarded"));
    }

    @Test
    void exposesActuatorHealthWithSecurityHeadersAndJsonErrors() throws Exception {
        HttpClient client = HttpClient.newHttpClient();

        for (String path : new String[]{"/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness"}) {
            HttpResponse<String> resp = client.send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, resp.statusCode());
            assertTrue(resp.body().contains("\"status\":\"UP\""));
            assertTrue(!resp.body().contains("components"));
            assertEquals("nosniff", resp.headers().firstValue("X-Content-Type-Options").orElse(""));
            assertEquals("DENY", resp.headers().firstValue("X-Frame-Options").orElse(""));
            assertEquals("no-referrer", resp.headers().firstValue("Referrer-Policy").orElse(""));
            assertEquals("default-src 'none'; frame-ancestors 'none'",
                    resp.headers().firstValue("Content-Security-Policy").orElse(""));
        }

        HttpResponse<String> notFound = client.send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/desconocido")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(404, notFound.statusCode());
        assertEquals("no-store", notFound.headers().firstValue("Cache-Control").orElse(""));
        assertEquals("nosniff", notFound.headers().firstValue("X-Content-Type-Options").orElse(""));
        assertEquals("DENY", notFound.headers().firstValue("X-Frame-Options").orElse(""));
        assertTrue(notFound.body().contains("\"error\":\"Recurso no encontrado\""));
    }

    private static HttpServer startUpstream() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                var xffValues = exchange.getRequestHeaders().get("X-Forwarded-For");
                String xff = xffValues == null ? "" : String.join(", ", xffValues);
                exchange.getResponseHeaders().add("X-Upstream-XFF", xff);
                byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                try (var output = exchange.getResponseBody()) {
                    output.write(body);
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException("Could not start test upstream", e);
        }
    }
}
