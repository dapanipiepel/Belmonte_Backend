package com.belmonte.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.gateway.config.HttpClientProperties;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayRoutingTest {
    private static final HttpServer usuarios = startUpstream("usuarios");
    private static final HttpServer vehiculos = startUpstream("vehiculos");
    private static final HttpServer viajes = startUpstream("viajes");

    @LocalServerPort
    private int port;

    @Autowired
    private HttpClientProperties httpClientProperties;

    @DynamicPropertySource
    static void routes(DynamicPropertyRegistry registry) {
        registry.add("USUARIOS_SERVICE_URI", () -> address(usuarios));
        registry.add("VEHICULOS_SERVICE_URI", () -> address(vehiculos));
        registry.add("VIAJES_SERVICE_URI", () -> address(viajes));
    }

    @AfterAll
    static void stopUpstreams() {
        usuarios.stop(0);
        vehiculos.stop(0);
        viajes.stop(0);
    }

    @Test
    void routesKnownPathsAndPreservesUpstreamErrors() throws Exception {
        for (String path : List.of("/api/auth/login", "/api/auth/logout", "/api/usuarios", "/api/usuarios/1",
                "/api/personas", "/api/roles", "/api/paises", "/api/tipos-documento",
                "/api/comunas", "/api/empresas", "/api/pasajeros", "/api/conductores",
                "/api/dispositivos", "/api/dispositivos/token")) {
            assertResponse(path, 200, "usuarios:" + path);
        }
        assertResponse("/api/vehiculos", 200, "vehiculos:/api/vehiculos");
        assertResponse("/api/vehiculos/catalogos/tipos", 200, "vehiculos:/api/vehiculos/catalogos/tipos");
        assertResponse("/api/vehiculos/catalogos/marcas", 200, "vehiculos:/api/vehiculos/catalogos/marcas");
        assertResponse("/api/vehiculos/catalogos/modelos", 200, "vehiculos:/api/vehiculos/catalogos/modelos");
        assertResponse("/api/traslados", 200, "viajes:/api/traslados");
        assertResponse("/api/traslados/42", 200, "viajes:/api/traslados/42");
        assertResponse("/api/traslados/qr/keys", 200, "viajes:/api/traslados/qr/keys");
        assertResponse("/api/vehiculos/failure", 503, "vehiculos:/api/vehiculos/failure");
        assertEquals(404, send("/api/unknown").statusCode());
        assertEquals(404, send("/api/auth/sessions/activa/validate").statusCode());
        assertEquals(404, send("/internal/conductores/1").statusCode());
        assertEquals(404, send("/internal/comunas/1").statusCode());
        HttpRequest resolverComunaInterno = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + "/internal/comunas/resolver"))
                .POST(HttpRequest.BodyPublishers.ofString("{\"nombreComuna\":\"Providencia\"}")).build();
        assertEquals(404, HttpClient.newHttpClient()
                .send(resolverComunaInterno, HttpResponse.BodyHandlers.discarding()).statusCode());
        assertEquals(404, send("/internal/usuarios/1/dispositivos-activos").statusCode());
        HttpRequest pasajerosInterno = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + "/internal/pasajeros/validar"))
                .POST(HttpRequest.BodyPublishers.ofString("{\"ids\":[1]}")).build();
        assertEquals(404, HttpClient.newHttpClient()
                .send(pasajerosInterno, HttpResponse.BodyHandlers.discarding()).statusCode());
        assertEquals(404, send("/internal/vehiculos/1").statusCode());
        assertEquals(404, send("/internal/barreras/123").statusCode());
        HttpRequest internalPrepare = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + "/internal/barreras/123"))
                .PUT(HttpRequest.BodyPublishers.noBody()).build();
        assertEquals(404, HttpClient.newHttpClient()
                .send(internalPrepare, HttpResponse.BodyHandlers.discarding()).statusCode());
        HttpRequest internalClose = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + "/internal/barreras/123/cerrar"))
                .POST(HttpRequest.BodyPublishers.noBody()).build();
        assertEquals(404, HttpClient.newHttpClient()
                .send(internalClose, HttpResponse.BodyHandlers.discarding()).statusCode());
        assertEquals(404, send("/api/viajes").statusCode());
    }

    @Test
    void routesDeviceRegistrationAndDeregistrationBodies() throws Exception {
        String path = "/api/dispositivos";
        String body = "{\"token\":\"fcm-token\",\"plataforma\":\"ANDROID\"}";
        for (String method : List.of("POST", "DELETE")) {
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                    .header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertEquals("usuarios:" + method + ":" + path + ":application/json:" + body, response.body());
        }
    }

    @Test
    void forwardsMethodQueryHeadersAndBody() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + "/api/usuarios/login?source=android"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"usuario\":\"prueba\"}"))
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        assertEquals("usuarios:POST:/api/usuarios/login?source=android:application/json:{\"usuario\":\"prueba\"}",
                response.body());
        assertEquals("upstream", response.headers().firstValue("X-Test-Origin").orElseThrow());
    }

    @Test
    void routesPassengerSearchInRequestBody() throws Exception {
        String body = "{\"campo\":\"NOMBRE\",\"texto\":\"prueba\",\"pagina\":0,\"tamano\":50}";
        HttpRequest request = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + "/api/pasajeros/busquedas"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        assertEquals("usuarios:POST:/api/pasajeros/busquedas:application/json:" + body, response.body());
    }

    @Test
    void routesIdentityPostsWithoutExposingInternalSessionValidation() throws Exception {
        for (String path : List.of("/api/invitaciones", "/api/invitaciones/1/revocar",
                "/api/auth/activar", "/api/auth/recuperacion", "/api/auth/recuperacion/cambiar",
                "/api/auth/renovar", "/api/auth/sesiones/revocar-otras", "/api/usuarios/correo-prueba")) {
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{}")).build();
            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertEquals("usuarios:POST:" + path + ":application/json:{}", response.body());
        }
        assertResponse("/api/auth/sesiones", 200, "usuarios:/api/auth/sesiones");
        assertResponse("/api/auth/sesiones/test-id", 200, "usuarios:/api/auth/sesiones/test-id");
        assertEquals(404, send("/api/auth/sessions/activa/validate").statusCode());
    }

    @Test
    void routesTrasladoQrEndpoints() throws Exception {
        assertResponse("/api/traslados/qr/keys", 200, "viajes:/api/traslados/qr/keys");

        HttpRequest emitir = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + "/api/traslados/42/qr"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> emitirResponse = HttpClient.newHttpClient()
                .send(emitir, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, emitirResponse.statusCode());
        assertEquals("viajes:POST:/api/traslados/42/qr:application/json:", emitirResponse.body());

        String verifyBody = "{\"qrToken\":\"eyJhbGciOiJFUzI1NiJ9.e30.sig\"}";
        HttpRequest verificar = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + "/api/traslados/42/qr/verificar"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(verifyBody))
                .build();
        HttpResponse<String> verificarResponse = HttpClient.newHttpClient()
                .send(verificar, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, verificarResponse.statusCode());
        assertEquals("viajes:POST:/api/traslados/42/qr/verificar:application/json:" + verifyBody,
                verificarResponse.body());
    }

    @Test
    void routesWebpayPaymentsAndEvaluacionesEndpointsAndBlocksInternalPagoAuth() throws Exception {
        String iniciarBody = "{\"trasladoId\":42,\"monto\":25000}";
        HttpRequest iniciar = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + "/api/pagos/webpay/iniciar"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(iniciarBody))
                .build();
        HttpResponse<String> iniciarResponse = HttpClient.newHttpClient()
                .send(iniciar, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, iniciarResponse.statusCode());
        assertEquals("viajes:POST:/api/pagos/webpay/iniciar:application/json:" + iniciarBody,
                iniciarResponse.body());

        String confirmarBody = "{\"trasladoId\":42,\"tokenWs\":\"tok-test\"}";
        HttpRequest confirmar = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + "/api/pagos/webpay/confirmar"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(confirmarBody))
                .build();
        HttpResponse<String> confirmarResponse = HttpClient.newHttpClient()
                .send(confirmar, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, confirmarResponse.statusCode());
        assertEquals("viajes:POST:/api/pagos/webpay/confirmar:application/json:" + confirmarBody,
                confirmarResponse.body());

        String evaluarBody = "{\"calificacion\":5,\"comentario\":\"Excelente\"}";
        HttpRequest evaluar = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + "/api/traslados/42/evaluar"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(evaluarBody))
                .build();
        HttpResponse<String> evaluarResponse = HttpClient.newHttpClient()
                .send(evaluar, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, evaluarResponse.statusCode());
        assertEquals("viajes:POST:/api/traslados/42/evaluar:application/json:" + evaluarBody,
                evaluarResponse.body());

        assertResponse("/api/traslados/conductores/20/calificacion", 200,
                "viajes:/api/traslados/conductores/20/calificacion");

        HttpRequest internalPagoAuth = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + "/internal/pagos/autorizar-empresa"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"usuarioId\":1,\"pasajeroIds\":[1]}"))
                .build();
        assertEquals(404, HttpClient.newHttpClient()
                .send(internalPagoAuth, HttpResponse.BodyHandlers.discarding()).statusCode());
    }

    @Test
    void routesPatchUsuarioEmpresa() throws Exception {
        String body = "{\"empresaId\":7}";
        HttpRequest request = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + "/api/usuarios/1/empresa"))
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        assertEquals("usuarios:PATCH:/api/usuarios/1/empresa:application/json:" + body, response.body());
    }

    @Test
    void stripsInternalSecretHeaderFromExternalRequests() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + "/api/usuarios/check-secret"))
                .header("X-Belmonte-Internal-Secret", "spoofed-secret")
                .GET().build();
        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        assertEquals("none", response.headers().firstValue("X-Received-Internal-Secret").orElseThrow());
    }

    @Test
    void bindsConfiguredTimeouts() {
        assertEquals(3000, httpClientProperties.getConnectTimeout());
        assertEquals(Duration.ofSeconds(10), httpClientProperties.getResponseTimeout());
    }

    private void assertResponse(String path, int status, String body) throws Exception {
        HttpResponse<String> response = send(path);
        assertEquals(status, response.statusCode());
        assertEquals(body, response.body());
    }

    private HttpResponse<String> send(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).GET().build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static String address(HttpServer server) {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static HttpServer startUpstream(String name) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                String result = name + ":" + path;
                if ("POST".equals(exchange.getRequestMethod())
                        || "DELETE".equals(exchange.getRequestMethod())
                        || "PATCH".equals(exchange.getRequestMethod())) {
                    result = name + ":" + exchange.getRequestMethod() + ":" + exchange.getRequestURI()
                            + ":" + exchange.getRequestHeaders().getFirst("Content-Type") + ":"
                            + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                }
                byte[] body = result.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("X-Test-Origin", "upstream");
                String internalSecret = exchange.getRequestHeaders().getFirst("X-Belmonte-Internal-Secret");
                exchange.getResponseHeaders().add("X-Received-Internal-Secret",
                        internalSecret == null ? "none" : internalSecret);
                exchange.sendResponseHeaders(path.endsWith("/failure") ? 503 : 200, body.length);
                try (var output = exchange.getResponseBody()) {
                    output.write(body);
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException("Could not start test upstream " + name, e);
        }
    }
}
