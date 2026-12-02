package com.belmonte.viajes_service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.belmonte.viajes_service.config.TarifaTrasladoProperties;
import com.belmonte.viajes_service.model.Ubicacion;
import com.belmonte.viajes_service.service.TarifaTrasladoService;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TarifaTrasladoServiceTest {

    @Test
    void calculaFormulaExactaConMultiplicadorYRedondeoClpEntero() {
        TarifaTrasladoService service = TarifaTrasladoService.conValoresPorDefecto();
        OffsetDateTime inicio = OffsetDateTime.parse("2026-12-10T09:00:00-03:00");
        OffsetDateTime termino = OffsetDateTime.parse("2026-12-10T09:40:00-03:00");

        // base=5000 + (20.5 * 900 = 18450) + (35 * 180 = 6300) = 29750
        // VAN multiplicador = 1.35 -> 29750 * 1.35 = 40162.5 -> 40163 CLP
        var resultado = service.calcular(
                new BigDecimal("20.5"),
                35,
                " van ",
                new Ubicacion(1L, "Origen", null, null),
                new Ubicacion(2L, "Destino", null, null),
                inicio,
                termino);

        assertEquals(new BigDecimal("20.50"), resultado.distanciaKm());
        assertEquals(35, resultado.duracionEstimadaMinutos());
        assertEquals("VAN", resultado.categoriaVehiculo());
        assertEquals(40163L, resultado.montoCalculado());
    }

    @Test
    void aplicaPisoMinimoCuandoCalculoEsInferior() {
        TarifaTrasladoService service = TarifaTrasladoService.conValoresPorDefecto();
        OffsetDateTime inicio = OffsetDateTime.parse("2026-12-10T09:00:00-03:00");
        OffsetDateTime termino = OffsetDateTime.parse("2026-12-10T09:05:00-03:00");

        // base=5000 + (1 * 900) + (5 * 180) = 6800 < minimo 8000 -> 8000 CLP
        var resultado = service.calcular(
                new BigDecimal("1.00"),
                5,
                "SEDAN",
                new Ubicacion(1L, "Origen", null, null),
                new Ubicacion(2L, "Destino", null, null),
                inicio,
                termino);

        assertEquals(8000L, resultado.montoCalculado());
    }

    @Test
    void usaValoresPorDefectoCuandoFaltanKmMinutosYCoordenadas() {
        TarifaTrasladoService service = TarifaTrasladoService.conValoresPorDefecto();

        // distancia defecto = 10.00 km, duracion defecto = 30 min, multiplicador defecto = 1.00
        // 5000 + 9000 + 5400 = 19400 CLP
        var resultado = service.calcular(null, null, null, null, null, null, null);

        assertEquals(new BigDecimal("10.00"), resultado.distanciaKm());
        assertEquals(30, resultado.duracionEstimadaMinutos());
        assertNull(resultado.categoriaVehiculo());
        assertEquals(19400L, resultado.montoCalculado());
    }

    @Test
    void estimaDistanciaHaversineYDuracionDesdeHorarioCuandoNoSeEnvian() {
        TarifaTrasladoService service = TarifaTrasladoService.conValoresPorDefecto();
        // Aeropuerto SCL (-33.3929, -70.7858) a Plaza de Armas (-33.4372, -70.6506) ~= 13.48 km
        Ubicacion origen = new Ubicacion(1L, "Aeropuerto SCL", new BigDecimal("-33.39290000"), new BigDecimal("-70.78580000"));
        Ubicacion destino = new Ubicacion(2L, "Plaza de Armas", new BigDecimal("-33.43720000"), new BigDecimal("-70.65060000"));
        OffsetDateTime inicio = OffsetDateTime.parse("2026-12-10T09:00:00-03:00");
        OffsetDateTime termino = OffsetDateTime.parse("2026-12-10T09:45:00-03:00");

        var resultado = service.calcular(null, null, "Ejecutivo", origen, destino, inicio, termino);

        assertTrue(resultado.distanciaKm().compareTo(new BigDecimal("13.00")) > 0
                && resultado.distanciaKm().compareTo(new BigDecimal("14.00")) < 0,
                "Distancia Haversine esperada ~13.48 km, fue " + resultado.distanciaKm());
        assertEquals(45, resultado.duracionEstimadaMinutos());
        assertEquals("EJECUTIVO", resultado.categoriaVehiculo());
        long esperado = service.calcularMontoClp(resultado.distanciaKm(), 45, "EJECUTIVO");
        assertEquals(esperado, resultado.montoCalculado());
    }

    @Test
    void soportaParametrosConfigurablesPersonalizados() {
        TarifaTrasladoProperties props = new TarifaTrasladoProperties();
        props.setBaseClp(new BigDecimal("6000"));
        props.setPorKmClp(new BigDecimal("1000"));
        props.setPorMinutoClp(new BigDecimal("200"));
        props.setMinimoClp(10000L);
        props.setMultiplicadores(Map.of("VIP", new BigDecimal("1.50")));

        TarifaTrasladoService service = new TarifaTrasladoService(props);
        // 6000 + (10 * 1000) + (20 * 200) = 20000 * 1.50 = 30000 CLP
        var resultado = service.calcular(new BigDecimal("10"), 20, "vip", null, null, null, null);
        assertEquals("VIP", resultado.categoriaVehiculo());
        assertEquals(30000L, resultado.montoCalculado());
    }
}
