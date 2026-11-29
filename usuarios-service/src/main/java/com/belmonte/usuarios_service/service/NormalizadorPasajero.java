package com.belmonte.usuarios_service.service;

import java.util.Locale;
import java.util.regex.Pattern;

public final class NormalizadorPasajero {
    private static final int MAX_CORREO = 120;
    private static final int MAX_LOCAL_CORREO = 64;
    private static final int MIN_DOCUMENTO_GENERICO = 2;
    private static final int MAX_DOCUMENTO = 30;
    private static final Pattern PATRON_LOCAL_CORREO =
            Pattern.compile("^[a-z0-9.!#$%&'*+/=?^_`{|}~-]+$");
    private static final Pattern PATRON_ETIQUETA_DOMINIO =
            Pattern.compile("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$");
    private static final Pattern PATRON_TLD =
            Pattern.compile("^[a-z]{2,}$");
    private static final Pattern PATRON_DOCUMENTO_GENERICO =
            Pattern.compile("^[A-Z0-9]+(?:-[A-Z0-9]+)*$");

    private NormalizadorPasajero() {}

    public static boolean esTipoRutChileno(String codigoTipo) {
        if (codigoTipo == null) {
            return false;
        }
        String codigo = codigoTipo.trim().toUpperCase(Locale.ROOT);
        return "RUT".equals(codigo) || "RUN".equals(codigo);
    }

    public static String normalizarCorreo(String correo) {
        if (correo == null || correo.isBlank()) {
            throw new IllegalArgumentException("Correo electronico invalido");
        }
        for (int i = 0; i < correo.length(); i++) {
            char c = correo.charAt(i);
            if ((c < 0x20) || c == 0x7F) {
                throw new IllegalArgumentException("Correo electronico invalido");
            }
        }
        String normalizado = correo.trim().toLowerCase(Locale.ROOT);
        if (normalizado.length() > MAX_CORREO) {
            throw new IllegalArgumentException("Correo electronico demasiado largo");
        }
        for (int i = 0; i < normalizado.length(); i++) {
            if (Character.isWhitespace(normalizado.charAt(i))) {
                throw new IllegalArgumentException("Correo electronico invalido");
            }
        }
        int arroba = normalizado.indexOf('@');
        if (arroba <= 0 || arroba != normalizado.lastIndexOf('@') || arroba == normalizado.length() - 1) {
            throw new IllegalArgumentException("Correo electronico invalido");
        }
        String local = normalizado.substring(0, arroba);
        String dominio = normalizado.substring(arroba + 1);
        if (local.length() > MAX_LOCAL_CORREO || local.startsWith(".") || local.endsWith(".")
                || local.contains("..") || !PATRON_LOCAL_CORREO.matcher(local).matches()) {
            throw new IllegalArgumentException("Correo electronico invalido");
        }
        if (dominio.startsWith(".") || dominio.endsWith(".") || dominio.contains("..")
                || !dominio.contains(".")) {
            throw new IllegalArgumentException("Correo electronico invalido");
        }
        String[] etiquetas = dominio.split("\\.");
        if (etiquetas.length < 2) {
            throw new IllegalArgumentException("Correo electronico invalido");
        }
        for (String etiqueta : etiquetas) {
            if (!PATRON_ETIQUETA_DOMINIO.matcher(etiqueta).matches()) {
                throw new IllegalArgumentException("Correo electronico invalido");
            }
        }
        if (!PATRON_TLD.matcher(etiquetas[etiquetas.length - 1]).matches()) {
            throw new IllegalArgumentException("Correo electronico invalido");
        }
        return normalizado;
    }

    public static String normalizarDocumento(String codigoTipo, String numeroDocumento) {
        if (esTipoRutChileno(codigoTipo)) {
            return RutChileno.normalizarYValidar(numeroDocumento);
        }
        return normalizarDocumentoGenerico(numeroDocumento);
    }

    public static String normalizarDocumentoGenerico(String numeroDocumento) {
        if (numeroDocumento == null || numeroDocumento.isBlank()) {
            throw new IllegalArgumentException("Numero de documento invalido");
        }
        String sinEspacios = numeroDocumento.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        if (sinEspacios.startsWith(".") || sinEspacios.endsWith(".")
                || sinEspacios.contains("..") || sinEspacios.contains(".-") || sinEspacios.contains("-.")) {
            throw new IllegalArgumentException("Numero de documento invalido");
        }
        String limpio = sinEspacios.replace(".", "");
        if (limpio.length() < MIN_DOCUMENTO_GENERICO || limpio.length() > MAX_DOCUMENTO
                || !PATRON_DOCUMENTO_GENERICO.matcher(limpio).matches()) {
            throw new IllegalArgumentException("Numero de documento invalido");
        }
        return limpio;
    }

    public static String claveCompactaRut(String rutNormalizado) {
        return rutNormalizado.replace("-", "");
    }

    public static boolean equivalenDocumentos(String codigoTipo, String documentoExistente,
            String documentoNormalizado) {
        if (documentoExistente == null || documentoNormalizado == null) {
            return false;
        }
        try {
            return documentoNormalizado.equals(normalizarDocumento(codigoTipo, documentoExistente));
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    public static boolean equivalenCorreos(String correoExistente, String correoNormalizado) {
        if (correoExistente == null || correoNormalizado == null) {
            return false;
        }
        try {
            return correoNormalizado.equals(normalizarCorreo(correoExistente));
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    public static String limpiarDocumentoParaBusqueda(String valor) {
        if (valor == null) {
            return "";
        }
        return valor.replace(".", "").replaceAll("\\s+", "");
    }
}
