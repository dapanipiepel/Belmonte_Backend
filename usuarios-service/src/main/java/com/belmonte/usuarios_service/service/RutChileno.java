package com.belmonte.usuarios_service.service;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class RutChileno {
    private static final Pattern PATRON_CUERPO = Pattern.compile("^[0-9]{1,9}$");
    private static final Pattern PATRON_DV = Pattern.compile("^[0-9K]$");
    private static final Pattern PATRON_COMPACTO = Pattern.compile("^([0-9]{1,9})([0-9K])$");

    private RutChileno() {}

    public static String normalizarYValidar(String rut) {
        if (rut == null || rut.isBlank()) {
            throw new IllegalArgumentException("RUT de empresa invalido");
        }
        String sinEspacios = rut.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        String cuerpo;
        char dv;
        int primerGuion = sinEspacios.indexOf('-');
        if (primerGuion >= 0) {
            if (primerGuion != sinEspacios.lastIndexOf('-')) {
                throw new IllegalArgumentException("Formato de RUT invalido");
            }
            String parteCuerpo = sinEspacios.substring(0, primerGuion);
            String parteDv = sinEspacios.substring(primerGuion + 1);
            if (parteCuerpo.isEmpty() || parteCuerpo.startsWith(".") || parteCuerpo.endsWith(".")
                    || parteCuerpo.contains("..") || !PATRON_DV.matcher(parteDv).matches()) {
                throw new IllegalArgumentException("Formato de RUT invalido");
            }
            cuerpo = parteCuerpo.replace(".", "");
            if (!PATRON_CUERPO.matcher(cuerpo).matches()) {
                throw new IllegalArgumentException("Formato de RUT invalido");
            }
            dv = parteDv.charAt(0);
        } else {
            if (sinEspacios.contains(".")) {
                throw new IllegalArgumentException("Formato de RUT invalido");
            }
            Matcher matcher = PATRON_COMPACTO.matcher(sinEspacios);
            if (!matcher.matches()) {
                throw new IllegalArgumentException("Formato de RUT invalido");
            }
            cuerpo = matcher.group(1);
            dv = matcher.group(2).charAt(0);
        }

        String cuerpoNormalizado = quitarCerosIniciales(cuerpo);
        if (cuerpoNormalizado.isEmpty()) {
            throw new IllegalArgumentException("Cuerpo de RUT invalido");
        }
        if (calcularDigitoVerificador(cuerpoNormalizado) != dv) {
            throw new IllegalArgumentException("Digito verificador de RUT invalido");
        }
        return cuerpoNormalizado + "-" + dv;
    }

    public static String limpiarParaBusqueda(String valor) {
        if (valor == null) {
            return "";
        }
        return valor.replace(".", "").replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }

    static char calcularDigitoVerificador(String cuerpoNumerico) {
        int suma = 0;
        int factor = 2;
        for (int i = cuerpoNumerico.length() - 1; i >= 0; i--) {
            int digito = cuerpoNumerico.charAt(i) - '0';
            suma += digito * factor;
            factor = (factor == 7) ? 2 : factor + 1;
        }
        int resto = 11 - (suma % 11);
        if (resto == 11) {
            return '0';
        }
        if (resto == 10) {
            return 'K';
        }
        return (char) ('0' + resto);
    }

    private static String quitarCerosIniciales(String digitos) {
        int inicio = 0;
        while (inicio < digitos.length() && digitos.charAt(inicio) == '0') {
            inicio++;
        }
        return digitos.substring(inicio);
    }
}
