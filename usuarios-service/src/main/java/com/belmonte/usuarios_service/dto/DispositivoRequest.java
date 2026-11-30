package com.belmonte.usuarios_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DispositivoRequest(
        @NotBlank @Size(max = 512) String token,
        @NotBlank @Size(max = 20) String plataforma) {}
