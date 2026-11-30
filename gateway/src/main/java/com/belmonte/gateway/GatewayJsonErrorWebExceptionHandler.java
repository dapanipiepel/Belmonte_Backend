package com.belmonte.gateway;

import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.webflux.error.ErrorWebExceptionHandler;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Component
public class GatewayJsonErrorWebExceptionHandler implements ErrorWebExceptionHandler, Ordered {

    private static final Logger log = LoggerFactory.getLogger(GatewayJsonErrorWebExceptionHandler.class);

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        ServerHttpResponse response = exchange.getResponse();
        if (response.isCommitted()) {
            return Mono.error(ex);
        }

        HttpStatusCode status = resolverEstado(ex);
        String mensaje = resolverMensaje(status);
        if (status.is5xxServerError()) {
            log.warn("Error en gateway ({}): {}", status.value(), ex.getClass().getSimpleName());
        }

        response.setStatusCode(status);
        HttpHeaders headers = response.getHeaders();
        headers.setContentType(new MediaType(MediaType.APPLICATION_JSON, StandardCharsets.UTF_8));
        headers.set(HttpHeaders.CACHE_CONTROL, "no-store");
        SecurityHeadersWebFilter.aplicarCabeceras(headers, exchange.getRequest().getURI().getPath());

        byte[] payload = ("{\"error\":\"" + mensaje + "\"}").getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = response.bufferFactory().wrap(payload);
        return response.writeWith(Mono.just(buffer));
    }

    private static HttpStatusCode resolverEstado(Throwable ex) {
        if (ex instanceof ResponseStatusException rse) {
            return rse.getStatusCode();
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }

    private static String resolverMensaje(HttpStatusCode status) {
        return switch (status.value()) {
            case 400 -> "Solicitud invalida";
            case 401 -> "No autorizado";
            case 403 -> "Acceso denegado";
            case 404 -> "Recurso no encontrado";
            case 405 -> "Metodo no permitido";
            case 415 -> "Tipo de contenido no soportado";
            case 429 -> "Limite de solicitudes alcanzado";
            case 502 -> "Servicio upstream no valido";
            case 503 -> "Servicio temporalmente no disponible";
            case 504 -> "Tiempo de espera agotado";
            default -> status.is4xxClientError() ? "Error en la solicitud" : "Error interno del servidor";
        };
    }

    @Override
    public int getOrder() {
        return -2;
    }
}
