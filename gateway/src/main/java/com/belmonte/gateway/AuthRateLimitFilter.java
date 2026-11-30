package com.belmonte.gateway;

import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Component
public class AuthRateLimitFilter implements GlobalFilter, Ordered {

    private static final long VENTANA_NANOS = 60_000_000_000L;
    private static final Set<String> RUTAS_SENSIBLES = Set.of(
            "/api/auth/login",
            "/api/auth/activar",
            "/api/auth/recuperacion",
            "/api/auth/recuperacion/cambiar"
    );
    private static final byte[] CUERPO_429 = "{\"error\":\"Limite de solicitudes alcanzado\"}"
            .getBytes(StandardCharsets.UTF_8);

    private final boolean enabled;
    private final int maxRequestsPerMinute;
    private final int maxOrigins;
    private final TrustedProxyResolver trustedProxyResolver;
    private final Map<String, Ventana> ventanas;

    public AuthRateLimitFilter(
            TrustedProxyResolver trustedProxyResolver,
            @Value("${belmonte.gateway.auth-rate-limit.enabled:true}") boolean enabled,
            @Value("${belmonte.gateway.auth-rate-limit.max-requests-per-minute:60}") int maxRequestsPerMinute,
            @Value("${belmonte.gateway.auth-rate-limit.max-origins:10000}") int maxOrigins) {
        if (maxRequestsPerMinute <= 0 || maxOrigins <= 0) {
            throw new IllegalStateException("Parametros de auth-rate-limit del gateway deben ser mayores a cero");
        }
        this.trustedProxyResolver = trustedProxyResolver;
        this.enabled = enabled;
        this.maxRequestsPerMinute = maxRequestsPerMinute;
        this.maxOrigins = maxOrigins;
        this.ventanas = new LinkedHashMap<>(64, 0.75f, true);
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        if (!enabled) {
            return chain.filter(exchange);
        }
        ServerHttpRequest request = exchange.getRequest();
        if (!HttpMethod.POST.equals(request.getMethod())
                || !RUTAS_SENSIBLES.contains(request.getURI().getPath())) {
            return chain.filter(exchange);
        }

        String clienteIp = trustedProxyResolver.resolveClientIp(request);
        if (!permitir(clienteIp)) {
            ServerHttpResponse response = exchange.getResponse();
            response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
            response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
            response.getHeaders().set(HttpHeaders.CACHE_CONTROL, "no-store");
            DataBuffer buffer = response.bufferFactory().wrap(CUERPO_429);
            return response.writeWith(Mono.just(buffer));
        }

        return chain.filter(exchange);
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }

    private synchronized boolean permitir(String origen) {
        long ahora = System.nanoTime();
        Ventana actual = ventanas.get(origen);
        if (actual == null || ahora - actual.inicio() >= VENTANA_NANOS) {
            asegurarCapacidad(ahora);
            ventanas.put(origen, new Ventana(ahora, 1));
            return true;
        }
        if (actual.cantidad() >= maxRequestsPerMinute) {
            return false;
        }
        ventanas.put(origen, new Ventana(actual.inicio(), actual.cantidad() + 1));
        return true;
    }

    private void asegurarCapacidad(long ahora) {
        if (ventanas.size() < maxOrigins) {
            return;
        }
        ventanas.values().removeIf(ventana -> ahora - ventana.inicio() >= VENTANA_NANOS);
        Iterator<Map.Entry<String, Ventana>> it = ventanas.entrySet().iterator();
        while (ventanas.size() >= maxOrigins && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    private record Ventana(long inicio, int cantidad) {}
}
