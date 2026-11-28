package com.belmonte.usuarios_service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.belmonte.usuarios_service.service.RutChileno;
import java.util.List;
import org.junit.jupiter.api.Test;

class RutChilenoTest {

    @Test
    void normalizaYValidaRutsValidos() {
        assertEquals("76000006-K", RutChileno.normalizarYValidar("76.000.006-k"));
        assertEquals("76000006-K", RutChileno.normalizarYValidar(" 76.000.006 - K "));
        assertEquals("76000006-K", RutChileno.normalizarYValidar("76000006k"));
        assertEquals("76000006-K", RutChileno.normalizarYValidar("076.000.006-k"));
        assertEquals("76123456-0", RutChileno.normalizarYValidar("76.123.456-0"));
        assertEquals("12345678-5", RutChileno.normalizarYValidar("12 345 678-5"));
        assertEquals("11111111-1", RutChileno.normalizarYValidar("111111111"));
        assertEquals("1-9", RutChileno.normalizarYValidar("1-9"));
        assertEquals("6-K", RutChileno.normalizarYValidar("6-k"));
    }

    @Test
    void rechazaFormatosYDigitosVerificadoresInvalidos() {
        for (String invalido : List.of(
                "",
                "   ",
                "TEST-1",
                "76.000.006-5",
                "76.123.456-1",
                "12.345.678-K",
                "0-0",
                "00.000.000-0",
                "12.345.678",
                "76.000.006--K",
                "76-000006-K",
                "76..000.006-K",
                ".76.000.006-K",
                "76.000.006.-K",
                "76.000.006-.K",
                "-K",
                "9",
                "1234567890-1")) {
            assertThrows(IllegalArgumentException.class, () -> RutChileno.normalizarYValidar(invalido),
                    "Debio rechazar: " + invalido);
        }
        assertThrows(IllegalArgumentException.class, () -> RutChileno.normalizarYValidar(null));
    }

    @Test
    void limpiaParaBusquedaSinPuntosNiEspaciosEnMayuscula() {
        assertEquals("76000006-K", RutChileno.limpiarParaBusqueda(" 76.000.006 - k "));
        assertEquals("76123", RutChileno.limpiarParaBusqueda("76.123"));
        assertEquals("", RutChileno.limpiarParaBusqueda(null));
    }
}
