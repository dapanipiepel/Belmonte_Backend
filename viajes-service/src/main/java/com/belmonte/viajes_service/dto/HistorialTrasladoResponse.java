package com.belmonte.viajes_service.dto;

import com.belmonte.viajes_service.model.HistorialEstado;
import java.time.OffsetDateTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record HistorialTrasladoResponse(
        Long id,
        String tipo,
        String estado,
        Long usuarioId,
        OffsetDateTime fechaHora,
        String motivo,
        Long conductorAnteriorId,
        Long conductorNuevoId,
        Long vehiculoAnteriorId,
        Long vehiculoNuevoId) {

    private static final Pattern REASIGNACION =
            Pattern.compile("conductor=(null|\\d+)->(null|\\d+); vehiculo=(null|\\d+)->(null|\\d+)");

    public static HistorialTrasladoResponse from(HistorialEstado historial) {
        String textoMotivo = historial.getMotivo();
        Long conductorAnterior = null;
        Long conductorNuevo = null;
        Long vehiculoAnterior = null;
        Long vehiculoNuevo = null;

        if (textoMotivo != null) {
            Matcher matcher = REASIGNACION.matcher(textoMotivo);
            if (matcher.find()) {
                conductorAnterior = parseId(matcher.group(1));
                conductorNuevo = parseId(matcher.group(2));
                vehiculoAnterior = parseId(matcher.group(3));
                vehiculoNuevo = parseId(matcher.group(4));
            }
        }

        String tipo = textoMotivo != null && textoMotivo.startsWith("Reasignacion")
                ? "REASIGNACION"
                : textoMotivo != null && textoMotivo.startsWith("Edicion de ruta")
                        ? "EDICION_RUTA"
                        : "ESTADO";

        return new HistorialTrasladoResponse(
                historial.getId(),
                tipo,
                historial.getEstado().getCodigo(),
                historial.getUsuarioId(),
                historial.getFechaCambio(),
                textoMotivo,
                conductorAnterior,
                conductorNuevo,
                vehiculoAnterior,
                vehiculoNuevo);
    }

    private static Long parseId(String valor) {
        return "null".equals(valor) ? null : Long.valueOf(valor);
    }
}
