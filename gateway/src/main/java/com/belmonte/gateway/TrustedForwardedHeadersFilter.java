package com.belmonte.gateway;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import org.springframework.cloud.gateway.filter.headers.HttpHeadersFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

@Component
public class TrustedForwardedHeadersFilter implements HttpHeadersFilter, Ordered {

    private static final String FORWARDED = "Forwarded";
    private static final String X_FORWARDED_FOR = "X-Forwarded-For";
    private static final String X_FORWARDED_PROTO = "X-Forwarded-Proto";
    private static final String X_FORWARDED_HOST = "X-Forwarded-Host";
    private static final String X_FORWARDED_PORT = "X-Forwarded-Port";

    private final TrustedProxyResolver trustedProxyResolver;

    public TrustedForwardedHeadersFilter(TrustedProxyResolver trustedProxyResolver) {
        this.trustedProxyResolver = trustedProxyResolver;
    }

    @Override
    public HttpHeaders filter(HttpHeaders input, ServerWebExchange exchange) {
        HttpHeaders updated = new HttpHeaders();
        updated.putAll(input);

        updated.remove(FORWARDED);
        updated.remove(X_FORWARDED_FOR);
        updated.remove(X_FORWARDED_PROTO);
        updated.remove(X_FORWARDED_HOST);
        updated.remove(X_FORWARDED_PORT);

        ServerHttpRequest request = exchange.getRequest();
        HttpHeaders originalHeaders = request.getHeaders();
        String peerIp = trustedProxyResolver.extractPeerIp(request.getRemoteAddress());
        boolean peerTrusted = trustedProxyResolver.isTrustedIp(peerIp);

        List<String> forwardedFor = new ArrayList<>();
        if (peerTrusted) {
            forwardedFor.addAll(trustedProxyResolver.extractForwardedChain(originalHeaders.get(X_FORWARDED_FOR)));
        }
        if (peerIp != null && !peerIp.isBlank()) {
            forwardedFor.add(peerIp);
        }
        if (!forwardedFor.isEmpty()) {
            updated.set(X_FORWARDED_FOR, String.join(", ", forwardedFor));
        }

        URI uri = request.getURI();
        String proto = peerTrusted ? firstSafe(originalHeaders.getFirst(X_FORWARDED_PROTO)) : "";
        if (proto.isEmpty() && uri.getScheme() != null) {
            proto = uri.getScheme();
        }
        if (!proto.isEmpty()) {
            updated.set(X_FORWARDED_PROTO, proto);
        }

        String host = peerTrusted ? firstSafe(originalHeaders.getFirst(X_FORWARDED_HOST)) : "";
        if (host.isEmpty()) {
            host = firstSafe(originalHeaders.getFirst(HttpHeaders.HOST));
        }
        if (!host.isEmpty()) {
            updated.set(X_FORWARDED_HOST, host);
        }

        String port = peerTrusted ? firstSafe(originalHeaders.getFirst(X_FORWARDED_PORT)) : "";
        if (port.isEmpty()) {
            int resolvedPort = uri.getPort();
            if (resolvedPort < 0) {
                resolvedPort = "https".equalsIgnoreCase(proto) ? 443 : 80;
            }
            port = String.valueOf(resolvedPort);
        }
        updated.set(X_FORWARDED_PORT, port);

        return updated;
    }

    @Override
    public boolean supports(Type type) {
        return Type.REQUEST.equals(type);
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }

    private static String firstSafe(String value) {
        return TrustedProxyResolver.sanitizeToken(value);
    }
}
