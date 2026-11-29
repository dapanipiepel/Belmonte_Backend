package com.belmonte.usuarios_service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.belmonte.usuarios_service.service.NormalizadorPasajero;
import java.util.List;
import org.junit.jupiter.api.Test;

class NormalizadorPasajeroTest {

    @Test
    void normalizaYValidaCorreos() {
        assertEquals("juan.perez+viajes@empresa.cl",
                NormalizadorPasajero.normalizarCorreo("  Juan.Perez+Viajes@Empresa.CL  "));
        assertEquals("pasajero@sub.example.invalid",
                NormalizadorPasajero.normalizarCorreo("PASAJERO@SUB.EXAMPLE.INVALID"));

        for (String invalido : List.of(
                "",
                "   ",
                "no-es-correo",
                "usuario@localhost",
                "usuario@dominio.c",
                "usuario@@example.com",
                ".usuario@example.com",
                "usuario.@example.com",
                "usu..ario@example.com",
                "usuario@.example.com",
                "usuario@example..com",
                "usuario@-example.com",
                "usuario@example-.com",
                "usu ario@example.com",
                "usuario@example.com\n",
                "a".repeat(65) + "@example.com",
                "a".repeat(60) + "@" + "b".repeat(56) + ".com")) {
            assertThrows(IllegalArgumentException.class,
                    () -> NormalizadorPasajero.normalizarCorreo(invalido),
                    "Debio rechazar correo: " + invalido);
        }
        assertThrows(IllegalArgumentException.class, () -> NormalizadorPasajero.normalizarCorreo(null));
    }

    @Test
    void normalizaYValidaDocumentosRutYGenericos() {
        assertTrue(NormalizadorPasajero.esTipoRutChileno("RUT"));
        assertTrue(NormalizadorPasajero.esTipoRutChileno(" run "));
        assertFalse(NormalizadorPasajero.esTipoRutChileno("PASAPORTE"));

        assertEquals("76000006-K", NormalizadorPasajero.normalizarDocumento("RUT", " 76.000.006 - k "));
        assertEquals("12345678-5", NormalizadorPasajero.normalizarDocumento("RUN", "012.345.678-5"));
        assertEquals("76000006-K", NormalizadorPasajero.normalizarDocumento("rut", "76000006k"));
        assertThrows(IllegalArgumentException.class,
                () -> NormalizadorPasajero.normalizarDocumento("RUT", "76.000.006-5"));

        assertEquals("AB123456", NormalizadorPasajero.normalizarDocumento("PASAPORTE", " ab 123456 "));
        assertEquals("30123456", NormalizadorPasajero.normalizarDocumento("DNI", " 30.123.456 "));
        assertEquals("DOC-A", NormalizadorPasajero.normalizarDocumento("OTRO", " doc-a "));
        assertEquals("999", NormalizadorPasajero.normalizarDocumento("OTRO", "999"));

        for (String invalido : List.of(
                "",
                "   ",
                "A",
                "DOC@123",
                "-DOC123",
                "DOC123-",
                "DOC--123",
                ".DOC123",
                "DOC123.",
                "DOC..123",
                "DOC.-123",
                "DOC-.123",
                "A".repeat(31))) {
            assertThrows(IllegalArgumentException.class,
                    () -> NormalizadorPasajero.normalizarDocumento("PASAPORTE", invalido),
                    "Debio rechazar documento: " + invalido);
        }
    }

    @Test
    void comparaEquivalenciaSinLanzarErroresConDatosLegados() {
        assertTrue(NormalizadorPasajero.equivalenDocumentos("RUT", "12.345.678-5", "12345678-5"));
        assertTrue(NormalizadorPasajero.equivalenDocumentos("DNI", " 30.123.456 ", "30123456"));
        assertFalse(NormalizadorPasajero.equivalenDocumentos("RUT", "LEGADO-INVALIDO", "12345678-5"));
        assertFalse(NormalizadorPasajero.equivalenDocumentos("RUT", null, "12345678-5"));

        assertTrue(NormalizadorPasajero.equivalenCorreos("Persona.X@Example.Invalid", "persona.x@example.invalid"));
        assertFalse(NormalizadorPasajero.equivalenCorreos("correo-invalido-legado", "persona.x@example.invalid"));
        assertFalse(NormalizadorPasajero.equivalenCorreos(null, "persona.x@example.invalid"));
    }
}
