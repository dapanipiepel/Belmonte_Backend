package com.belmonte.viajes_service.service;

import com.belmonte.viajes_service.security.SecretValidation;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
public class DispositivosUsuariosClient {
    private static final Logger log = LoggerFactory.getLogger(DispositivosUsuariosClient.class);

    private final String usuariosUri;
    private final String internalApiSecret;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    public DispositivosUsuariosClient(
            @Value("${usuarios.service.uri}") String usuariosUri,
            @Value("${internal.api.secret}") String internalApiSecret,
            ObjectMapper json) {
        this.usuariosUri = usuariosUri;
        this.internalApiSecret = SecretValidation.requireStrongSecret("internal.api.secret", internalApiSecret);
        this.json = json;
    }

    public List<String> tokensActivos(Long usuarioId) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(
                        usuariosUri + "/internal/usuarios/" + usuarioId + "/dispositivos-activos"))
                .timeout(Duration.ofSeconds(3))
                .header("X-Belmonte-Internal-Secret", internalApiSecret)
                .GET()
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException exception) {
            throw new IllegalStateException("No se pudieron consultar los dispositivos del usuario", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Se interrumpio la consulta de dispositivos del usuario", exception);
        }
        if (response.statusCode() != 200) {
            throw new IllegalStateException(
                    "La consulta de dispositivos respondio HTTP " + response.statusCode());
        }
        try {
            JsonNode result = json.readTree(response.body());
            if (result == null || !result.isArray()) {
                throw new IllegalStateException("Respuesta interna de dispositivos invalida");
            }
            List<String> tokens = new ArrayList<>(result.size());
            for (JsonNode token : result) {
                if (!token.isTextual() || token.asString().isBlank()) {
                    throw new IllegalStateException("Respuesta interna de dispositivos invalida");
                }
                tokens.add(token.asString());
            }
            return List.copyOf(tokens);
        } catch (JacksonException exception) {
            throw new IllegalStateException("Respuesta interna de dispositivos invalida", exception);
        }
    }

    public void desactivarTokens(List<String> tokens) {
        if (tokens == null || tokens.isEmpty()) {
            return;
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(
                        usuariosUri + "/internal/dispositivos/desactivar"))
                .timeout(Duration.ofSeconds(3))
                .header("X-Belmonte-Internal-Secret", internalApiSecret)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("tokens", tokens))))
                .build();
        try {
            HttpResponse<Void> response = http.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() != 204 && response.statusCode() != 200) {
                log.warn("No se pudieron desactivar {} tokens FCM invalidos en usuarios-service: HTTP {}",
                        tokens.size(), response.statusCode());
            }
        } catch (IOException exception) {
            log.warn("Error de comunicacion al desactivar tokens FCM invalidos: {}",
                    exception.getClass().getSimpleName());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            log.warn("Se interrumpio la desactivacion de tokens FCM invalidos");
        }
    }
}
