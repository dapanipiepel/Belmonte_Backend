package com.belmonte.viajes_service.service;

import com.belmonte.viajes_service.config.TarifaTrasladoProperties;
import com.belmonte.viajes_service.model.Traslado;
import com.belmonte.viajes_service.model.Ubicacion;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Locale;
import org.springframework.stereotype.Service;

@Service
public class TarifaTrasladoService {

    private static final double RADIO_TIERRA_KM = 6371.0;

    private final TarifaTrasladoProperties properties;

    public TarifaTrasladoService(TarifaTrasladoProperties properties) {
        this.properties = properties;
    }

    public static TarifaTrasladoService conValoresPorDefecto() {
        return new TarifaTrasladoService(new TarifaTrasladoProperties());
    }

    public ResultadoTarifa calcular(
            BigDecimal distanciaKmSolicitada,
            Integer duracionMinutosSolicitada,
            String categoriaVehiculoSolicitada,
            Ubicacion origen,
            Ubicacion destino,
            OffsetDateTime inicio,
            OffsetDateTime terminoEstimado) {
        BigDecimal distanciaKm = resolverDistanciaKm(distanciaKmSolicitada, origen, destino);
        int duracionMinutos = resolverDuracionMinutos(duracionMinutosSolicitada, inicio, terminoEstimado);
        String categoriaNormalizada = normalizarCategoria(categoriaVehiculoSolicitada);
        long montoCalculado = calcularMontoClp(distanciaKm, duracionMinutos, categoriaNormalizada);
        return new ResultadoTarifa(distanciaKm, duracionMinutos, categoriaNormalizada, montoCalculado);
    }

    public ResultadoTarifa recalcular(Traslado traslado, String nuevaCategoriaVehiculo) {
        String categoria = nuevaCategoriaVehiculo != null && !nuevaCategoriaVehiculo.isBlank()
                ? nuevaCategoriaVehiculo
                : traslado.getCategoriaVehiculo();
        return calcular(
                traslado.getDistanciaKm(),
                traslado.getDuracionEstimadaMinutos(),
                categoria,
                traslado.getOrigen(),
                traslado.getDestino(),
                traslado.getFechaHoraViaje(),
                traslado.getFechaHoraTerminoEstimado());
    }

    public long calcularMontoClp(BigDecimal distanciaKm, int duracionMinutos, String categoriaNormalizada) {
        BigDecimal distancia = distanciaKm != null && distanciaKm.compareTo(BigDecimal.ZERO) >= 0
                ? distanciaKm
                : properties.getDistanciaDefectoKm();
        int minutos = duracionMinutos > 0 ? duracionMinutos : properties.getDuracionDefectoMinutos();

        BigDecimal subtotal = properties.getBaseClp()
                .add(distancia.multiply(properties.getPorKmClp()))
                .add(BigDecimal.valueOf(minutos).multiply(properties.getPorMinutoClp()));

        BigDecimal multiplicador = resolverMultiplicador(categoriaNormalizada);
        long redondeado = subtotal.multiply(multiplicador)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact();
        return Math.max(properties.getMinimoClp(), redondeado);
    }

    public BigDecimal resolverDistanciaKm(BigDecimal distanciaSolicitada, Ubicacion origen, Ubicacion destino) {
        if (distanciaSolicitada != null && distanciaSolicitada.compareTo(BigDecimal.ZERO) >= 0) {
            return distanciaSolicitada.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal haversine = calcularDistanciaHaversineKm(origen, destino);
        if (haversine != null) {
            return haversine;
        }
        return properties.getDistanciaDefectoKm().setScale(2, RoundingMode.HALF_UP);
    }

    public int resolverDuracionMinutos(Integer duracionSolicitada, OffsetDateTime inicio, OffsetDateTime termino) {
        if (duracionSolicitada != null && duracionSolicitada > 0) {
            return duracionSolicitada;
        }
        if (inicio != null && termino != null && termino.isAfter(inicio)) {
            long minutos = Duration.between(inicio, termino).toMinutes();
            if (minutos > 0 && minutos <= Integer.MAX_VALUE) {
                return (int) minutos;
            }
        }
        return properties.getDuracionDefectoMinutos();
    }

    public String normalizarCategoria(String categoria) {
        if (categoria == null || categoria.isBlank()) {
            return null;
        }
        String sinAcentos = Normalizer.normalize(categoria.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        String limpia = sinAcentos.toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (limpia.isEmpty()) {
            return null;
        }
        return limpia.length() > 30 ? limpia.substring(0, 30) : limpia;
    }

    public BigDecimal resolverMultiplicador(String categoriaNormalizada) {
        if (categoriaNormalizada == null || categoriaNormalizada.isBlank()) {
            return properties.getMultiplicadorDefecto();
        }
        return properties.getMultiplicadores()
                .getOrDefault(categoriaNormalizada, properties.getMultiplicadorDefecto());
    }

    private BigDecimal calcularDistanciaHaversineKm(Ubicacion origen, Ubicacion destino) {
        if (origen == null || destino == null
                || origen.getLatitud() == null || origen.getLongitud() == null
                || destino.getLatitud() == null || destino.getLongitud() == null) {
            return null;
        }
        double lat1 = Math.toRadians(origen.getLatitud().doubleValue());
        double lon1 = Math.toRadians(origen.getLongitud().doubleValue());
        double lat2 = Math.toRadians(destino.getLatitud().doubleValue());
        double lon2 = Math.toRadians(destino.getLongitud().doubleValue());

        double dLat = lat2 - lat1;
        double dLon = lon2 - lon1;
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        double km = RADIO_TIERRA_KM * c;
        return BigDecimal.valueOf(km).setScale(2, RoundingMode.HALF_UP);
    }

    public record ResultadoTarifa(
            BigDecimal distanciaKm,
            int duracionEstimadaMinutos,
            String categoriaVehiculo,
            long montoCalculado) {}
}
