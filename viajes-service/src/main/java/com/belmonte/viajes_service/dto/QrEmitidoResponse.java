package com.belmonte.viajes_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;

@Schema(description = "QR firmado y verificable emitido para un traslado asignado o en curso")
public record QrEmitidoResponse(
        @Schema(description = "Token JWS compacto firmado con ES256 para codificar en el código QR")
        String qrToken,
        @Schema(description = "ID del traslado asociado", example = "42")
        Long trasladoId,
        @Schema(description = "ID del conductor asignado al traslado", example = "10")
        Long conductorId,
        @Schema(description = "Identificador de la clave criptográfica usada para firmar", example = "belmonte-qr-v1")
        String kid,
        @Schema(description = "Identificador único UUID del token QR", example = "550e8400-e29b-41d4-a716-446655440000")
        String jti,
        @Schema(description = "Instante UTC de emisión del token QR")
        OffsetDateTime issuedAt,
        @Schema(description = "Instante UTC de vencimiento del token QR")
        OffsetDateTime expiresAt,
        @Schema(description = "Ventana de vigencia del token en segundos", example = "900")
        long ttlSeconds,
        @Schema(description = "Versión del esquema del token QR", example = "1")
        int schemaVersion
) {}
