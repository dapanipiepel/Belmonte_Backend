package com.belmonte.viajes_service.service;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class WebpayClient {
    private static final Logger log = LoggerFactory.getLogger(WebpayClient.class);
    private static final String TRANSACTIONS_PATH = "/rswebpaytransaction/api/webpay/v1.2/transactions";

    private final String baseUrl;
    private final String commerceCode;
    private final String apiKey;
    private final String ambiente;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    public WebpayClient(
            @Value("${webpay.base-url:https://webpay3gint.transbank.cl}") String baseUrl,
            @Value("${webpay.commerce-code:597055555532}") String commerceCode,
            @Value("${webpay.api-key:579B532A7440BB0C9079DED94D31EA1615BACEB56610332264630D42D0A36B1C}") String apiKey,
            @Value("${webpay.ambiente:INTEGRACION}") String ambiente,
            ObjectMapper json) {
        String sanitizedBaseUrl = baseUrl == null ? "" : baseUrl.trim().replaceAll("/+$", "");
        if (sanitizedBaseUrl.isEmpty() || sanitizedBaseUrl.contains("webpay3g.transbank.cl")) {
            throw new IllegalStateException(
                    "webpay.base-url debe apuntar a un ambiente de pruebas/integracion (no produccion)");
        }
        this.baseUrl = sanitizedBaseUrl;
        this.commerceCode = commerceCode == null ? "" : commerceCode.trim();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.ambiente = ambiente == null || ambiente.isBlank() ? "INTEGRACION" : ambiente.trim();
        this.json = json;
    }

    public String getAmbiente() {
        return ambiente;
    }

    public WebpayInicioResult iniciarTransaccion(
            String buyOrder, String sessionId, BigDecimal monto, String returnUrl) {
        String body = json.writeValueAsString(Map.of(
                "buy_order", buyOrder,
                "session_id", sessionId,
                "amount", monto,
                "return_url", returnUrl));

        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + TRANSACTIONS_PATH))
                .timeout(Duration.ofSeconds(8))
                .header("Tbk-Api-Key-Id", commerceCode)
                .header("Tbk-Api-Key-Secret", apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        JsonNode response = enviar(request, "iniciar");
        JsonNode tokenNode = response.get("token");
        JsonNode urlNode = response.get("url");
        if (tokenNode == null || !tokenNode.isTextual() || tokenNode.asString().isBlank()
                || urlNode == null || !urlNode.isTextual() || urlNode.asString().isBlank()) {
            log.warn("Respuesta invalida de Webpay al iniciar transaccion");
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Respuesta invalida desde pasarela Webpay");
        }
        return new WebpayInicioResult(tokenNode.asString(), urlNode.asString());
    }

    public WebpayConfirmacionResult confirmarTransaccion(String tokenWs) {
        String encodedToken = URLEncoder.encode(tokenWs, StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + TRANSACTIONS_PATH + "/" + encodedToken))
                .timeout(Duration.ofSeconds(8))
                .header("Tbk-Api-Key-Id", commerceCode)
                .header("Tbk-Api-Key-Secret", apiKey)
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.noBody())
                .build();

        JsonNode response = enviar(request, "confirmar");
        String status = response.hasNonNull("status") && response.get("status").isTextual()
                ? response.get("status").asString()
                : "";
        Integer responseCode = response.hasNonNull("response_code") && response.get("response_code").isNumber()
                ? response.get("response_code").intValue()
                : null;
        BigDecimal amount = response.hasNonNull("amount") && response.get("amount").isNumber()
                ? response.get("amount").decimalValue()
                : null;
        String buyOrder = response.hasNonNull("buy_order") && response.get("buy_order").isTextual()
                ? response.get("buy_order").asString()
                : null;

        boolean aprobado = "AUTHORIZED".equalsIgnoreCase(status) && Integer.valueOf(0).equals(responseCode);
        return new WebpayConfirmacionResult(aprobado, amount, buyOrder, status, responseCode);
    }

    private JsonNode enviar(HttpRequest request, String operacion) {
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException exception) {
            log.warn("No se pudo conectar a Webpay al {}: {}", operacion, exception.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Pasarela de pagos Webpay no disponible");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            log.warn("Se interrumpio la comunicacion con Webpay al {}", operacion);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Pasarela de pagos Webpay no disponible");
        }

        int statusCode = response.statusCode();
        if (statusCode == 400 || statusCode == 422 || statusCode == 404) {
            log.warn("Webpay rechazo la solicitud al {} con HTTP {}", operacion, statusCode);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Transaccion Webpay invalida o expirada");
        }
        if (statusCode < 200 || statusCode >= 300) {
            log.warn("Webpay respondio HTTP {} al {}", statusCode, operacion);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Pasarela de pagos Webpay no disponible");
        }
        try {
            JsonNode tree = json.readTree(response.body());
            if (tree == null || !tree.isObject()) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Respuesta invalida desde pasarela Webpay");
            }
            return tree;
        } catch (JacksonException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Respuesta invalida desde pasarela Webpay");
        }
    }

    public record WebpayInicioResult(String token, String url) {}

    public record WebpayConfirmacionResult(
            boolean aprobado,
            BigDecimal monto,
            String buyOrder,
            String status,
            Integer responseCode) {}
}
