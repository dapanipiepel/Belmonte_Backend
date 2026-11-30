package com.belmonte.viajes_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;

@Schema(description = "Resultado estructurado de la verificación online de un token QR de traslado")
public record QrVerificacionResponse(
        @Schema(description = "Indica si el token QR es criptográficamente válido y consistente con el traslado actual", example = "true")
        boolean valid,
        @Schema(description = "Código de resultado o motivo de rechazo (OK, TOKEN_INVALIDO, CLAVE_DESCONOCIDA, FIRMA_INVALIDA, TOKEN_EXPIRADO, TRASLADO_NO_COINCIDE, ESTADO_TRASLADO_INVALIDO, CONDUCTOR_NO_COINCIDE)", example = "OK")
        String motivo,
        @Schema(description = "ID del traslado consultado", example = "42")
        Long trasladoId,
        @Schema(description = "Estado actual del traslado en el sistema", example = "ASIGNADO")
        String estadoActual,
        @Schema(description = "ID del conductor actualmente asignado al traslado", example = "10")
        Long conductorId,
        @Schema(description = "ID del vehículo actualmente asignado al traslado", example = "5")
        Long vehiculoId,
        @Schema(description = "Identificador de clave (kid) declarado en el token, si pudo leerse", example = "belmonte-qr-v1")
        String kid,
        @Schema(description = "Identificador único (jti) del token, si pudo validarse", example = "550e8400-e29b-41d4-a716-446655440000")
        String jti,
        @Schema(description = "Instante UTC de expiración del token, si pudo leerse")
        OffsetDateTime expiresAt,
        @Schema(description = "Instante UTC en que se realizó la verificación")
        OffsetDateTime verificadoEn
) {}
