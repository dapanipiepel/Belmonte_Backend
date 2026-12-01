package com.belmonte.viajes_service.dto;

import java.math.BigDecimal;

public record IniciarPagoWebpayResponse(
        Long trasladoId,
        BigDecimal monto,
        String buyOrder,
        String sessionId,
        String url,
        String token,
        String ambiente) {
}
