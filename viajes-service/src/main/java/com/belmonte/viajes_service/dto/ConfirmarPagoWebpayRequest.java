package com.belmonte.viajes_service.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record ConfirmarPagoWebpayRequest(
        @NotNull @Positive Long trasladoId,
        @Size(max = 255) String tokenWs,
        Boolean cancelado,
        @DecimalMin("1.00") @Digits(integer = 10, fraction = 2) BigDecimal monto) {
}
