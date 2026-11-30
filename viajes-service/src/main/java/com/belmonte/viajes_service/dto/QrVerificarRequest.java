package com.belmonte.viajes_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Solicitud de verificación online de un token QR firmado")
public record QrVerificarRequest(
        @Schema(description = "Token JWS compacto leído desde el código QR")
        @NotBlank(message = "El token QR es obligatorio")
        @Size(max = 4096, message = "El token QR excede el tamaño máximo permitido")
        String qrToken
) {}
