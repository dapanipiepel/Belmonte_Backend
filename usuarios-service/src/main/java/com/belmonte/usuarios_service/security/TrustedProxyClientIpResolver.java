package com.belmonte.usuarios_service.security;

import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class TrustedProxyClientIpResolver {

    public static final String CLIENT_IP_ATTRIBUTE = TrustedProxyClientIpResolver.class.getName() + ".CLIENT_IP";

    private final List<CidrRule> trustedRules;

    public TrustedProxyClientIpResolver(
            @Value("${belmonte.proxy.trusted-ips:127.0.0.1,::1,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16}")
            String trustedIpsConfig) {
        this.trustedRules = parseRules(trustedIpsConfig);
    }

    public boolean esProxyConfiable(String address) {
        byte[] ipBytes = parseIp(address);
        if (ipBytes == null) {
            return false;
        }
        for (CidrRule rule : trustedRules) {
            if (rule.matches(ipBytes)) {
                return true;
            }
        }
        return false;
    }

    public String resolverIpCliente(HttpServletRequest request) {
        if (request == null) {
            return "desconocido";
        }
        Object resolvedAttr = request.getAttribute(CLIENT_IP_ATTRIBUTE);
        if (resolvedAttr instanceof String cached && !cached.isBlank()) {
            return cached;
        }
        return resolverDesdeHeadersSiConfiable(request);
    }

    public String resolverDesdeHeadersSiConfiable(HttpServletRequest request) {
        String peer = normalizeAddress(request.getRemoteAddr());
        if (!esProxyConfiable(peer)) {
            return peer;
        }
        String xff = request.getHeader("X-Forwarded-For");
        if (xff == null || xff.isBlank()) {
            return peer;
        }
        String[] entries = xff.split(",");
        String fallback = null;
        for (int i = entries.length - 1; i >= 0; i--) {
            String candidate = normalizeAddress(entries[i]);
            if (candidate.isEmpty() || parseIp(candidate) == null) {
                continue;
            }
            if (fallback == null) {
                fallback = candidate;
            }
            if (!esProxyConfiable(candidate)) {
                return candidate;
            }
        }
        return fallback != null ? fallback : peer;
    }

    private static List<CidrRule> parseRules(String config) {
        List<CidrRule> rules = new ArrayList<>();
        if (config == null || config.isBlank()) {
            return List.of();
        }
        for (String token : config.split(",")) {
            String trimmed = token.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int slash = trimmed.indexOf('/');
            String ipPart = slash >= 0 ? trimmed.substring(0, slash).trim() : trimmed;
            byte[] network = parseIp(ipPart);
            if (network == null) {
                throw new IllegalStateException("Entrada invalida en belmonte.proxy.trusted-ips: " + trimmed);
            }
            int maxBits = network.length * 8;
            int prefixLength = maxBits;
            if (slash >= 0) {
                try {
                    prefixLength = Integer.parseInt(trimmed.substring(slash + 1).trim());
                } catch (NumberFormatException exception) {
                    throw new IllegalStateException("Prefijo CIDR invalido en belmonte.proxy.trusted-ips: " + trimmed);
                }
                if (prefixLength < 0 || prefixLength > maxBits) {
                    throw new IllegalStateException("Prefijo CIDR fuera de rango en belmonte.proxy.trusted-ips: " + trimmed);
                }
            }
            rules.add(new CidrRule(network, prefixLength));
        }
        return List.copyOf(rules);
    }

    private static String normalizeAddress(String raw) {
        if (raw == null) {
            return "desconocido";
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("[") && trimmed.contains("]")) {
            trimmed = trimmed.substring(1, trimmed.indexOf(']'));
        }
        return trimmed;
    }

    private static byte[] parseIp(String candidate) {
        if (candidate == null || candidate.isBlank()) {
            return null;
        }
        String trimmed = normalizeAddress(candidate);
        if (!esLiteralIp(trimmed)) {
            return null;
        }
        try {
            byte[] bytes = InetAddress.getByName(trimmed).getAddress();
            if (bytes.length == 16 && isIpv4Mapped(bytes)) {
                byte[] v4 = new byte[4];
                System.arraycopy(bytes, 12, v4, 0, 4);
                return v4;
            }
            return bytes;
        } catch (UnknownHostException exception) {
            return null;
        }
    }

    private static boolean esLiteralIp(String value) {
        boolean hasDot = value.indexOf('.') >= 0;
        boolean hasColon = value.indexOf(':') >= 0;
        if (!hasDot && !hasColon) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean valid = (c >= '0' && c <= '9')
                    || (c >= 'a' && c <= 'f')
                    || (c >= 'A' && c <= 'F')
                    || c == '.' || c == ':';
            if (!valid) {
                return false;
            }
        }
        return true;
    }

    private static boolean isIpv4Mapped(byte[] addr) {
        for (int i = 0; i < 10; i++) {
            if (addr[i] != 0) {
                return false;
            }
        }
        return addr[10] == (byte) 0xFF && addr[11] == (byte) 0xFF;
    }

    private record CidrRule(byte[] network, int prefixLength) {
        boolean matches(byte[] candidate) {
            if (candidate.length != network.length) {
                return false;
            }
            int fullBytes = prefixLength / 8;
            int remainingBits = prefixLength % 8;
            for (int i = 0; i < fullBytes; i++) {
                if (candidate[i] != network[i]) {
                    return false;
                }
            }
            if (remainingBits > 0) {
                int mask = (0xFF << (8 - remainingBits)) & 0xFF;
                return (candidate[fullBytes] & mask) == (network[fullBytes] & mask);
            }
            return true;
        }
    }
}
