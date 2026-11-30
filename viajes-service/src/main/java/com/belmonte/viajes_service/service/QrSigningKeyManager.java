package com.belmonte.viajes_service.service;

import com.belmonte.viajes_service.dto.QrJwksResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECFieldFp;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.security.spec.EllipticCurve;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class QrSigningKeyManager {

    private static final Logger log = LoggerFactory.getLogger(QrSigningKeyManager.class);
    private static final int P256_FIELD_BITS = 256;
    private static final int P256_COORDINATE_BYTES = 32;

    private final String activeKid;
    private final ECPrivateKey activePrivateKey;
    private final ECPublicKey activePublicKey;
    private final Map<String, ECPublicKey> verificationKeys;

    @Autowired
    public QrSigningKeyManager(
            @Value("${qr.signing.kid:belmonte-qr-v1}") String activeKid,
            @Value("${qr.signing.private-key-pem:}") String privateKeyPem,
            @Value("${qr.signing.previous-public-keys:}") String previousPublicKeysConfig,
            @Value("${qr.signing.require-configured-key:false}") boolean requireConfiguredKey) {
        String normalizedKid = normalizeKid(activeKid);
        if (privateKeyPem != null && !privateKeyPem.isBlank()) {
            this.activeKid = normalizedKid;
            this.activePrivateKey = parseEcPrivateKey(privateKeyPem);
            this.activePublicKey = derivePublicKey(this.activePrivateKey);
        } else if (requireConfiguredKey) {
            throw new IllegalStateException(
                    "QR_SIGNING_PRIVATE_KEY_PEM es obligatorio cuando qr.signing.require-configured-key=true");
        } else {
            KeyPair ephemeral = generateEphemeralP256KeyPair();
            this.activeKid = normalizedKid;
            this.activePrivateKey = (ECPrivateKey) ephemeral.getPrivate();
            this.activePublicKey = (ECPublicKey) ephemeral.getPublic();
            log.warn("QR_SIGNING_PRIVATE_KEY_PEM no configurada; usando clave efimera EC P-256 en memoria (kid={}). "
                    + "Configure QR_SIGNING_PRIVATE_KEY_PEM y QR_SIGNING_REQUIRE_CONFIGURED_KEY=true en produccion.",
                    this.activeKid);
        }

        Map<String, ECPublicKey> keys = new LinkedHashMap<>();
        keys.put(this.activeKid, this.activePublicKey);
        for (Map.Entry<String, ECPublicKey> entry : parsePreviousPublicKeys(previousPublicKeysConfig).entrySet()) {
            if (keys.containsKey(entry.getKey())) {
                throw new IllegalStateException(
                        "kid duplicado en configuracion de claves QR: " + entry.getKey());
            }
            keys.put(entry.getKey(), entry.getValue());
        }
        this.verificationKeys = Collections.unmodifiableMap(keys);
    }

    public QrSigningKeyManager(String activeKid, KeyPair activeKeyPair, Map<String, ECPublicKey> previousPublicKeys) {
        this.activeKid = normalizeKid(activeKid);
        if (!(activeKeyPair.getPrivate() instanceof ECPrivateKey ecPrivate)
                || !(activeKeyPair.getPublic() instanceof ECPublicKey ecPublic)) {
            throw new IllegalArgumentException("El par de claves QR debe ser EC P-256");
        }
        validateP256(ecPrivate.getParams());
        validateP256(ecPublic.getParams());
        this.activePrivateKey = ecPrivate;
        this.activePublicKey = ecPublic;

        Map<String, ECPublicKey> keys = new LinkedHashMap<>();
        keys.put(this.activeKid, this.activePublicKey);
        if (previousPublicKeys != null) {
            for (Map.Entry<String, ECPublicKey> entry : previousPublicKeys.entrySet()) {
                String kid = normalizeKid(entry.getKey());
                validateP256(entry.getValue().getParams());
                if (keys.containsKey(kid)) {
                    throw new IllegalStateException("kid duplicado en configuracion de claves QR: " + kid);
                }
                keys.put(kid, entry.getValue());
            }
        }
        this.verificationKeys = Collections.unmodifiableMap(keys);
    }

    public String activeKid() {
        return activeKid;
    }

    public ECPrivateKey activePrivateKey() {
        return activePrivateKey;
    }

    public ECPublicKey activePublicKey() {
        return activePublicKey;
    }

    public Optional<ECPublicKey> publicKeyFor(String kid) {
        if (kid == null || kid.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(verificationKeys.get(kid));
    }

    public QrJwksResponse jwks() {
        List<QrJwksResponse.QrJwkKey> list = new ArrayList<>(verificationKeys.size());
        for (Map.Entry<String, ECPublicKey> entry : verificationKeys.entrySet()) {
            list.add(toJwk(entry.getKey(), entry.getValue()));
        }
        return new QrJwksResponse(List.copyOf(list));
    }

    public static KeyPair generateEphemeralP256KeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            return generator.generateKeyPair();
        } catch (Exception exception) {
            throw new IllegalStateException("No se pudo generar el par de claves EC P-256", exception);
        }
    }

    public static ECPrivateKey parseEcPrivateKey(String pemOrBase64) {
        try {
            byte[] der = decodePemOrBase64(pemOrBase64, "PRIVATE KEY");
            KeyFactory keyFactory = KeyFactory.getInstance("EC");
            var privateKey = keyFactory.generatePrivate(new PKCS8EncodedKeySpec(der));
            if (!(privateKey instanceof ECPrivateKey ecPrivateKey)) {
                throw new IllegalArgumentException("La clave privada QR no es EC");
            }
            validateP256(ecPrivateKey.getParams());
            return ecPrivateKey;
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalStateException("No se pudo cargar la clave privada EC P-256 para firma QR", exception);
        }
    }

    public static ECPublicKey parseEcPublicKey(String pemOrBase64) {
        try {
            byte[] der = decodePemOrBase64(pemOrBase64, "PUBLIC KEY");
            KeyFactory keyFactory = KeyFactory.getInstance("EC");
            var publicKey = keyFactory.generatePublic(new X509EncodedKeySpec(der));
            if (!(publicKey instanceof ECPublicKey ecPublicKey)) {
                throw new IllegalArgumentException("La clave publica QR no es EC");
            }
            validateP256(ecPublicKey.getParams());
            return ecPublicKey;
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalStateException("No se pudo cargar la clave publica EC P-256 para verificacion QR", exception);
        }
    }

    public static ECPublicKey derivePublicKey(ECPrivateKey privateKey) {
        ECParameterSpec params = privateKey.getParams();
        validateP256(params);
        ECPoint q = scalarMultiply(params.getGenerator(), privateKey.getS(), params.getCurve());
        try {
            KeyFactory keyFactory = KeyFactory.getInstance("EC");
            return (ECPublicKey) keyFactory.generatePublic(new ECPublicKeySpec(q, params));
        } catch (Exception exception) {
            throw new IllegalStateException("No se pudo derivar la clave publica EC P-256", exception);
        }
    }

    private static Map<String, ECPublicKey> parsePreviousPublicKeys(String config) {
        if (config == null || config.isBlank()) {
            return Map.of();
        }
        Map<String, ECPublicKey> result = new LinkedHashMap<>();
        for (String entry : config.split(";")) {
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int separator = trimmed.indexOf('=');
            if (separator <= 0 || separator == trimmed.length() - 1) {
                throw new IllegalStateException(
                        "Formato invalido en qr.signing.previous-public-keys; use kid=PEM_O_BASE64 separados por ';'");
            }
            String kid = normalizeKid(trimmed.substring(0, separator));
            String keyMaterial = trimmed.substring(separator + 1).trim();
            if (result.containsKey(kid)) {
                throw new IllegalStateException("kid duplicado en qr.signing.previous-public-keys: " + kid);
            }
            result.put(kid, parseEcPublicKey(keyMaterial));
        }
        return result;
    }

    private static QrJwksResponse.QrJwkKey toJwk(String kid, ECPublicKey publicKey) {
        ECPoint point = publicKey.getW();
        String x = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(toFixedLengthUnsigned(point.getAffineX(), P256_COORDINATE_BYTES));
        String y = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(toFixedLengthUnsigned(point.getAffineY(), P256_COORDINATE_BYTES));
        return new QrJwksResponse.QrJwkKey("EC", "P-256", "sig", "ES256", kid, x, y);
    }

    private static byte[] toFixedLengthUnsigned(BigInteger value, int length) {
        byte[] raw = value.toByteArray();
        if (raw.length == length) {
            return raw;
        }
        byte[] fixed = new byte[length];
        if (raw.length > length) {
            int offset = raw.length - length;
            for (int i = 0; i < offset; i++) {
                if (raw[i] != 0) {
                    throw new IllegalStateException("Coordenada EC excede " + length + " bytes");
                }
            }
            System.arraycopy(raw, offset, fixed, 0, length);
        } else {
            System.arraycopy(raw, 0, fixed, length - raw.length, raw.length);
        }
        return fixed;
    }

    private static byte[] decodePemOrBase64(String input, String expectedLabel) {
        String normalized = input.replace("\\n", "\n").replace("\r", "").trim();
        String cleaned = normalized
                .replace("-----BEGIN " + expectedLabel + "-----", "")
                .replace("-----END " + expectedLabel + "-----", "")
                .replaceAll("\\s+", "");
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("Material de clave vacio para " + expectedLabel);
        }
        return Base64.getDecoder().decode(cleaned);
    }

    private static String normalizeKid(String kid) {
        if (kid == null || kid.isBlank()) {
            throw new IllegalStateException("qr.signing.kid no puede estar vacio");
        }
        String trimmed = kid.trim();
        if (trimmed.length() > 64 || trimmed.chars().anyMatch(Character::isWhitespace)) {
            throw new IllegalStateException("qr.signing.kid invalido");
        }
        return trimmed;
    }

    private static void validateP256(ECParameterSpec params) {
        if (params == null || !(params.getCurve().getField() instanceof ECFieldFp field)
                || field.getFieldSize() != P256_FIELD_BITS) {
            throw new IllegalArgumentException("Solo se admite la curva EC P-256 (secp256r1) para ES256");
        }
    }

    private static ECPoint scalarMultiply(ECPoint base, BigInteger scalar, EllipticCurve curve) {
        ECFieldFp field = (ECFieldFp) curve.getField();
        BigInteger p = field.getP();
        BigInteger a = curve.getA();

        ECPoint result = ECPoint.POINT_INFINITY;
        ECPoint addend = base;
        BigInteger k = scalar;
        while (k.signum() > 0) {
            if (k.testBit(0)) {
                result = addPoints(result, addend, p, a);
            }
            addend = doublePoint(addend, p, a);
            k = k.shiftRight(1);
        }
        return result;
    }

    private static ECPoint addPoints(ECPoint p1, ECPoint p2, BigInteger p, BigInteger a) {
        if (p1.equals(ECPoint.POINT_INFINITY)) {
            return p2;
        }
        if (p2.equals(ECPoint.POINT_INFINITY)) {
            return p1;
        }
        BigInteger x1 = p1.getAffineX();
        BigInteger y1 = p1.getAffineY();
        BigInteger x2 = p2.getAffineX();
        BigInteger y2 = p2.getAffineY();

        if (x1.equals(x2)) {
            if (y1.equals(y2)) {
                return doublePoint(p1, p, a);
            }
            return ECPoint.POINT_INFINITY;
        }
        BigInteger lambda = y2.subtract(y1).mod(p)
                .multiply(x2.subtract(x1).mod(p).modInverse(p))
                .mod(p);
        BigInteger x3 = lambda.multiply(lambda).subtract(x1).subtract(x2).mod(p);
        BigInteger y3 = lambda.multiply(x1.subtract(x3)).subtract(y1).mod(p);
        return new ECPoint(x3, y3);
    }

    private static ECPoint doublePoint(ECPoint point, BigInteger p, BigInteger a) {
        if (point.equals(ECPoint.POINT_INFINITY)) {
            return ECPoint.POINT_INFINITY;
        }
        BigInteger x1 = point.getAffineX();
        BigInteger y1 = point.getAffineY();
        if (y1.signum() == 0) {
            return ECPoint.POINT_INFINITY;
        }
        BigInteger numerator = BigInteger.valueOf(3).multiply(x1).multiply(x1).add(a).mod(p);
        BigInteger denominator = BigInteger.TWO.multiply(y1).mod(p);
        BigInteger lambda = numerator.multiply(denominator.modInverse(p)).mod(p);
        BigInteger x3 = lambda.multiply(lambda).subtract(BigInteger.TWO.multiply(x1)).mod(p);
        BigInteger y3 = lambda.multiply(x1.subtract(x3)).subtract(y1).mod(p);
        return new ECPoint(x3, y3);
    }
}
