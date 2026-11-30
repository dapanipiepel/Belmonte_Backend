package com.belmonte.gateway;

import java.math.BigInteger;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;

@Component
public class TrustedProxyResolver {

    private final List<CidrRange> trustedRanges;

    public TrustedProxyResolver(
            @Value("${belmonte.gateway.trusted-proxies:127.0.0.1/32,::1/128,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16}")
                    String configuredCidrs) {
        this.trustedRanges = parseCidrs(configuredCidrs);
    }

    public String extractPeerIp(InetSocketAddress remoteAddress) {
        if (remoteAddress == null) {
            return null;
        }
        InetAddress addr = remoteAddress.getAddress();
        if (addr != null) {
            return normalizarIp(addr.getHostAddress());
        }
        return normalizarIp(remoteAddress.getHostString());
    }

    public boolean isTrustedIp(String ip) {
        if (ip == null || ip.isBlank()) {
            return false;
        }
        InetAddress address = parseAddress(ip);
        if (address == null) {
            return false;
        }
        for (CidrRange range : trustedRanges) {
            if (range.matches(address)) {
                return true;
            }
        }
        return false;
    }

    public String resolveClientIp(ServerHttpRequest request) {
        String peerIp = extractPeerIp(request.getRemoteAddress());
        if (peerIp == null || peerIp.isBlank()) {
            return "desconocido";
        }
        if (!isTrustedIp(peerIp)) {
            return peerIp;
        }
        List<String> forwardedChain = extractForwardedChain(request.getHeaders().get("X-Forwarded-For"));
        for (int i = forwardedChain.size() - 1; i >= 0; i--) {
            String candidate = forwardedChain.get(i);
            if (!isTrustedIp(candidate)) {
                return candidate;
            }
        }
        return peerIp;
    }

    public List<String> extractForwardedChain(List<String> headerValues) {
        List<String> result = new ArrayList<>();
        if (headerValues == null) {
            return result;
        }
        for (String header : headerValues) {
            if (header == null || header.isBlank()) {
                continue;
            }
            for (String part : header.split(",")) {
                String clean = sanitizeToken(part);
                if (!clean.isEmpty()) {
                    result.add(clean);
                }
            }
        }
        return result;
    }

    static String sanitizeToken(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.indexOf('\r') >= 0 || trimmed.indexOf('\n') >= 0) {
            return "";
        }
        return trimmed;
    }

    private static String normalizarIp(String raw) {
        if (raw == null) {
            return null;
        }
        String clean = raw.trim();
        int zoneIdx = clean.indexOf('%');
        if (zoneIdx > 0) {
            clean = clean.substring(0, zoneIdx);
        }
        return clean;
    }

    private static List<CidrRange> parseCidrs(String configured) {
        List<CidrRange> ranges = new ArrayList<>();
        if (configured == null || configured.isBlank()) {
            return ranges;
        }
        for (String token : configured.split(",")) {
            String entry = token.trim();
            if (entry.isEmpty()) {
                continue;
            }
            ranges.add(CidrRange.parse(entry));
        }
        return List.copyOf(ranges);
    }

    private static InetAddress parseAddress(String raw) {
        String clean = normalizarIp(raw);
        if (clean == null || clean.isEmpty()) {
            return null;
        }
        if (clean.startsWith("[") && clean.endsWith("]")) {
            clean = clean.substring(1, clean.length() - 1);
        }
        // Only accept IP literals (avoid DNS lookups on attacker-supplied values)
        if (!looksLikeIpLiteral(clean)) {
            return null;
        }
        try {
            return InetAddress.getByName(clean);
        } catch (UnknownHostException e) {
            return null;
        }
    }

    private static boolean looksLikeIpLiteral(String value) {
        boolean hasColon = value.indexOf(':') >= 0;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean valid = (c >= '0' && c <= '9')
                    || (hasColon && ((c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F') || c == ':'))
                    || c == '.';
            if (!valid) {
                return false;
            }
        }
        return true;
    }

    private record CidrRange(byte[] networkBytes, int prefixLength) {

        static CidrRange parse(String cidr) {
            String[] parts = cidr.split("/", 2);
            InetAddress address = parseAddress(parts[0]);
            if (address == null) {
                throw new IllegalStateException("Proxy confiable invalido en belmonte.gateway.trusted-proxies: " + cidr);
            }
            byte[] bytes = address.getAddress();
            int maxBits = bytes.length * 8;
            int prefix = parts.length == 2 ? Integer.parseInt(parts[1].trim()) : maxBits;
            if (prefix < 0 || prefix > maxBits) {
                throw new IllegalStateException("Prefijo CIDR invalido en belmonte.gateway.trusted-proxies: " + cidr);
            }
            return new CidrRange(bytes, prefix);
        }

        boolean matches(InetAddress candidate) {
            byte[] candidateBytes = candidate.getAddress();
            if (candidateBytes.length != networkBytes.length) {
                return false;
            }
            int totalBits = networkBytes.length * 8;
            if (prefixLength == 0) {
                return true;
            }
            BigInteger mask = BigInteger.ONE.shiftLeft(totalBits).subtract(BigInteger.ONE)
                    .shiftRight(totalBits - prefixLength)
                    .shiftLeft(totalBits - prefixLength);
            BigInteger net = new BigInteger(1, networkBytes).and(mask);
            BigInteger target = new BigInteger(1, candidateBytes).and(mask);
            return net.equals(target);
        }
    }
}
