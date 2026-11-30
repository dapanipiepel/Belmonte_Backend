package com.belmonte.usuarios_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Datos para crear o editar una empresa cliente")
public record EmpresaRequest(
        @Schema(description = "RUT de la empresa", example = "76.123.456-0")
        @NotBlank @Size(max = 20) String rutEmpresa,
        @Schema(description = "Razón social de la empresa", example = "Transportes Belmonte SpA")
        @NotBlank @Size(max = 150) String razonSocial,
        @Schema(description = "Teléfono de contacto", example = "+56221234567")
        @Size(max = 20) String telefono,
        @Schema(description = "Correo electrónico corporativo", example = "contacto@belmonte.cl")
        @Email @Size(max = 120) String email) {}
