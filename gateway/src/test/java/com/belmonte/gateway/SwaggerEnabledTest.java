package com.belmonte.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "springdoc.api-docs.enabled=true",
            "springdoc.swagger-ui.enabled=true"
        })
class SwaggerEnabledTest {

    private static final HttpServer usuarios = startUpstream("usuarios");
    private static final HttpServer vehiculos = startUpstream("vehiculos");
    private static final HttpServer viajes = startUpstream("viajes");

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
    void exposesSwaggerUiAndAggregatedApiDocsWhenEnabled() throws Exception {
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();

        HttpResponse<String> swaggerUi = client.send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/swagger-ui.html")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, swaggerUi.statusCode());
        assertTrue(swaggerUi.body().contains("swagger-ui"));

        HttpResponse<String> swaggerConfig = client.send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/v3/api-docs/swagger-config"))
                        .GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, swaggerConfig.statusCode());
        assertTrue(swaggerConfig.body().contains("/v3/api-docs/usuarios"));
        assertTrue(swaggerConfig.body().contains("/v3/api-docs/vehiculos"));
        assertTrue(swaggerConfig.body().contains("/v3/api-docs/viajes"));

        for (String service : new String[]{"usuarios", "vehiculos", "viajes"}) {
            HttpResponse<String> docs = client.send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/v3/api-docs/" + service))
                            .GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, docs.statusCode());
            assertEquals(service + ":/v3/api-docs", docs.body());
        }
    }

    private static HttpServer startUpstream(String name) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                byte[] body = (name + ":" + exchange.getRequestURI().getPath()).getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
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
