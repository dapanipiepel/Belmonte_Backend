package com.belmonte.viajes_service.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record IniciarPagoWebpayRequest(
        @NotNull @Positive Long trasladoId,
        @DecimalMin("1.00") @Digits(integer = 10, fraction = 2) BigDecimal monto,
        @Size(max = 500) String returnUrl) {

    public IniciarPagoWebpayRequest(Long trasladoId, String returnUrl) {
        this(trasladoId, null, returnUrl);
    }
}
