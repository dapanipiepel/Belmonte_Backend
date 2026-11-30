package com.belmonte.viajes_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Conjunto de claves públicas JWKS (RFC 7517) para verificar firmas ES256 de códigos QR")
public record QrJwksResponse(
        @Schema(description = "Claves públicas activas y en rotación aceptadas para verificación")
        List<QrJwkKey> keys
) {
    @Schema(description = "Clave pública EC P-256 en formato JWK")
    public record QrJwkKey(
            @Schema(description = "Tipo de clave", example = "EC")
            String kty,
            @Schema(description = "Curva elíptica", example = "P-256")
            String crv,
            @Schema(description = "Uso de la clave", example = "sig")
            String use,
            @Schema(description = "Algoritmo JWS soportado", example = "ES256")
            String alg,
            @Schema(description = "Identificador de clave para rotación", example = "belmonte-qr-v1")
            String kid,
            @Schema(description = "Coordenada X en Base64URL sin padding (32 bytes)")
            String x,
            @Schema(description = "Coordenada Y en Base64URL sin padding (32 bytes)")
            String y
    ) {}
}
