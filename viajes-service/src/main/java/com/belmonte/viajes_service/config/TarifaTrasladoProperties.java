package com.belmonte.viajes_service.config;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "tarifa.traslado")
public class TarifaTrasladoProperties {

    private BigDecimal baseClp = new BigDecimal("5000");
    private BigDecimal porKmClp = new BigDecimal("900");
    private BigDecimal porMinutoClp = new BigDecimal("180");
    private long minimoClp = 8000L;
    private BigDecimal distanciaDefectoKm = new BigDecimal("10.00");
    private int duracionDefectoMinutos = 30;
    private BigDecimal multiplicadorDefecto = BigDecimal.ONE;
    private Map<String, BigDecimal> multiplicadores = defaultMultiplicadores();

    private static Map<String, BigDecimal> defaultMultiplicadores() {
        Map<String, BigDecimal> defaults = new LinkedHashMap<>();
        defaults.put("ESTANDAR", new BigDecimal("1.00"));
        defaults.put("SEDAN", new BigDecimal("1.00"));
        defaults.put("AUTO", new BigDecimal("1.00"));
        defaults.put("HATCHBACK", new BigDecimal("1.00"));
        defaults.put("SUV", new BigDecimal("1.20"));
        defaults.put("EJECUTIVO", new BigDecimal("1.25"));
        defaults.put("VAN", new BigDecimal("1.35"));
        defaults.put("MINIVAN", new BigDecimal("1.35"));
        defaults.put("SPRINTER", new BigDecimal("1.50"));
        defaults.put("MINIBUS", new BigDecimal("1.60"));
        defaults.put("BUS", new BigDecimal("2.00"));
        return defaults;
    }

    public BigDecimal getBaseClp() {
        return baseClp;
    }

    public void setBaseClp(BigDecimal baseClp) {
        if (baseClp != null && baseClp.compareTo(BigDecimal.ZERO) >= 0) {
            this.baseClp = baseClp;
        }
    }

    public BigDecimal getPorKmClp() {
        return porKmClp;
    }

    public void setPorKmClp(BigDecimal porKmClp) {
        if (porKmClp != null && porKmClp.compareTo(BigDecimal.ZERO) >= 0) {
            this.porKmClp = porKmClp;
        }
    }

    public BigDecimal getPorMinutoClp() {
        return porMinutoClp;
    }

    public void setPorMinutoClp(BigDecimal porMinutoClp) {
        if (porMinutoClp != null && porMinutoClp.compareTo(BigDecimal.ZERO) >= 0) {
            this.porMinutoClp = porMinutoClp;
        }
    }

    public long getMinimoClp() {
        return minimoClp;
    }

    public void setMinimoClp(long minimoClp) {
        if (minimoClp > 0) {
            this.minimoClp = minimoClp;
        }
    }

    public BigDecimal getDistanciaDefectoKm() {
        return distanciaDefectoKm;
    }

    public void setDistanciaDefectoKm(BigDecimal distanciaDefectoKm) {
        if (distanciaDefectoKm != null && distanciaDefectoKm.compareTo(BigDecimal.ZERO) >= 0) {
            this.distanciaDefectoKm = distanciaDefectoKm;
        }
    }

    public int getDuracionDefectoMinutos() {
        return duracionDefectoMinutos;
    }

    public void setDuracionDefectoMinutos(int duracionDefectoMinutos) {
        if (duracionDefectoMinutos > 0) {
            this.duracionDefectoMinutos = duracionDefectoMinutos;
        }
    }

    public BigDecimal getMultiplicadorDefecto() {
        return multiplicadorDefecto;
    }

    public void setMultiplicadorDefecto(BigDecimal multiplicadorDefecto) {
        if (multiplicadorDefecto != null && multiplicadorDefecto.compareTo(BigDecimal.ZERO) > 0) {
            this.multiplicadorDefecto = multiplicadorDefecto;
        }
    }

    public Map<String, BigDecimal> getMultiplicadores() {
        return multiplicadores;
    }

    public void setMultiplicadores(Map<String, BigDecimal> multiplicadores) {
        if (multiplicadores != null) {
            Map<String, BigDecimal> merged = defaultMultiplicadores();
            multiplicadores.forEach((clave, valor) -> {
                if (clave != null && !clave.isBlank() && valor != null && valor.compareTo(BigDecimal.ZERO) > 0) {
                    merged.put(clave.trim().toUpperCase(java.util.Locale.ROOT), valor);
                }
            });
            this.multiplicadores = merged;
        }
    }
}
