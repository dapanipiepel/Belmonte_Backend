package com.belmonte.viajes_service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.belmonte.viajes_service.dto.UbicacionRequest;
import com.belmonte.viajes_service.service.ValidacionRecursosClient;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

class ComunaResolucionClientTest {

    @Test
    void resuelveComunaPorNombreOIdYValidaEntradas() throws Exception {
        AtomicReference<String> ultimoPayload = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/comunas/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String body;
            if ("POST".equals(exchange.getRequestMethod()) && "/internal/comunas/resolver".equals(path)) {
                ultimoPayload.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                body = "{\"idComuna\":77,\"nombreComuna\":\"Providencia\",\"idRegion\":1,\"nombreRegion\":\"General\",\"idPais\":1}";
            } else {
                String id = path.substring("/internal/comunas/".length());
                body = "{\"idComuna\":" + id + "}";
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            String uri = "http://127.0.0.1:" + server.getAddress().getPort();
            var client = new ValidacionRecursosClient(uri, uri, "secret-test-32-bytes-minimum-0001", new ObjectMapper());

            assertEquals(5L, client.resolverComuna(new UbicacionRequest(5L, "Av. Test 1", null, null)));
            assertEquals(77L, client.resolverComuna(
                    new UbicacionRequest(null, "  Providencia ", null, "Metropolitana", "Chile", "Av. Test 2", null, null)));
            assertEquals(true, ultimoPayload.get().contains("\"nombreComuna\":\"Providencia\""));
            assertEquals(true, ultimoPayload.get().contains("\"nombreRegion\":\"Metropolitana\""));

            ResponseStatusException bad = assertThrows(ResponseStatusException.class, () ->
                    client.resolverComuna(new UbicacionRequest(null, "   ", null, null, null, "Av. Test 3", null, null)));
            assertEquals(HttpStatus.BAD_REQUEST, bad.getStatusCode());
        } finally {
            server.stop(0);
        }
    }
}
