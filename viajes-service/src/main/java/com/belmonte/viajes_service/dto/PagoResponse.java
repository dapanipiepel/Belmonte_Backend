package com.belmonte.viajes_service.dto;

import com.belmonte.viajes_service.model.Pago;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record PagoResponse(
        Long pagoId,
        Long trasladoId,
        BigDecimal monto,
        String metodoPago,
        String estadoPago,
        String numeroBoleta,
        OffsetDateTime fechaPago) {

    public static PagoResponse from(Pago pago) {
        return new PagoResponse(
                pago.getId(),
                pago.getTraslado().getId(),
                pago.getMonto(),
                pago.getMetodoPago().getCodigo(),
                pago.getEstadoPago().getCodigo(),
                pago.getNumeroBoleta(),
                pago.getFechaPago());
    }
}
