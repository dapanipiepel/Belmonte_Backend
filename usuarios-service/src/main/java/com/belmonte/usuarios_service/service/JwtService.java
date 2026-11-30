package com.belmonte.usuarios_service.service;

import com.belmonte.usuarios_service.security.SecretValidation;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

@Service
public class JwtService {

    private final SecretKey key;
    private final long expirationMillis;

    public JwtService(
            @Value("${jwt.secret}") String secret,
            @Value("${jwt.expiration:43200000}") long expirationMillis) {
        String validatedSecret = SecretValidation.requireStrongSecret("jwt.secret", secret);
        byte[] keyBytes;
        try {
            keyBytes = MessageDigest.getInstance("SHA-256")
                    .digest(validatedSecret.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 no disponible", exception);
        }
        this.key = Keys.hmacShaKeyFor(keyBytes);
        this.expirationMillis = expirationMillis;
    }

    public String createToken(String subject, Long usuarioId, String sessionId, List<String> roles) {
        return createToken(subject, usuarioId, sessionId, roles, Instant.now());
    }

    public String createToken(String subject, Long usuarioId, String sessionId, List<String> roles, Instant now) {
        Instant expires = now.plusMillis(expirationMillis);

        return Jwts.builder()
                .subject(subject)
                .claims(Map.of(
                        "usuarioId", usuarioId,
                        "roles", roles,
                        "sessionId", sessionId,
                        "issuedAt", now.toEpochMilli(),
                        "expiresAt", expires.toEpochMilli()
                ))
                .issuedAt(Date.from(now))
                .expiration(Date.from(expires))
                .signWith(key)
                .compact();
    }

    public Claims parseToken(String token) {
        return parseToken(token, Instant.now());
    }

    public Claims parseToken(String token, Instant now) {
        return Jwts.parser()
                .verifyWith(key)
                .clock(() -> Date.from(now))
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public long getExpirationMillis() {
        return expirationMillis;
    }
}
