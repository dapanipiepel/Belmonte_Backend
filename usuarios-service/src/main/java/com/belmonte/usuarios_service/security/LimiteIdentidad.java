package com.belmonte.usuarios_service.security;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.LongSupplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class LimiteIdentidad {
    public static final long DEFAULT_VENTANA_NANOS = 60_000_000_000L;
    public static final int DEFAULT_MAX_ORIGENES = 10_000;

    private final long ventanaNanos;
    private final int maxOrigenes;
    private final int limiteIdentidadPorIp;
    private final int limiteLoginPorIp;
    private final int limiteLoginPorCuenta;
    private final LongSupplier relojNanos;
    private final Map<String, Ventana> ventanas;

    @Autowired
    public LimiteIdentidad(
            @Value("${auth.rate-limit.identidad-por-ip:10}") int limiteIdentidadPorIp,
            @Value("${auth.rate-limit.login-por-ip:30}") int limiteLoginPorIp,
            @Value("${auth.rate-limit.login-por-cuenta:10}") int limiteLoginPorCuenta,
            @Value("${auth.rate-limit.max-origenes:10000}") int maxOrigenes) {
        this(DEFAULT_VENTANA_NANOS, maxOrigenes, limiteIdentidadPorIp, limiteLoginPorIp,
                limiteLoginPorCuenta, System::nanoTime);
    }

    public LimiteIdentidad(
            long ventanaNanos,
            int maxOrigenes,
            int limiteIdentidadPorIp,
            int limiteLoginPorIp,
            int limiteLoginPorCuenta,
            LongSupplier relojNanos) {
        if (ventanaNanos <= 0 || maxOrigenes <= 0
                || limiteIdentidadPorIp <= 0 || limiteLoginPorIp <= 0 || limiteLoginPorCuenta <= 0) {
            throw new IllegalStateException("Parametros de rate limiting deben ser mayores a cero");
        }
        this.ventanaNanos = ventanaNanos;
        this.maxOrigenes = maxOrigenes;
        this.limiteIdentidadPorIp = limiteIdentidadPorIp;
        this.limiteLoginPorIp = limiteLoginPorIp;
        this.limiteLoginPorCuenta = limiteLoginPorCuenta;
        this.relojNanos = relojNanos;
        this.ventanas = new LinkedHashMap<>(64, 0.75f, true);
    }

    public synchronized void comprobar(String origen) {
        long ahora = relojNanos.getAsLong();
        String clave = "id:" + normalizar(origen);
        consumirClave(clave, limiteIdentidadPorIp, ahora);
    }

    public synchronized void comprobarLogin(String ip, String emailNormalizado) {
        long ahora = relojNanos.getAsLong();
        String claveIp = "login:ip:" + normalizar(ip);
        String claveCuenta = "login:cuenta:" + normalizar(emailNormalizado);
        verificarDisponible(claveIp, limiteLoginPorIp, ahora);
        verificarDisponible(claveCuenta, limiteLoginPorCuenta, ahora);
        incrementar(claveIp, ahora);
        incrementar(claveCuenta, ahora);
    }

    public synchronized int tamanoActual() {
        return ventanas.size();
    }

    private void consumirClave(String clave, int maximo, long ahora) {
        verificarDisponible(clave, maximo, ahora);
        incrementar(clave, ahora);
    }

    private void verificarDisponible(String clave, int maximo, long ahora) {
        Ventana actual = ventanas.get(clave);
        if (actual == null) {
            return;
        }
        if (ahora - actual.inicio() >= ventanaNanos) {
            ventanas.remove(clave);
            return;
        }
        if (actual.cantidad() >= maximo) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Limite de solicitudes alcanzado");
        }
    }

    private void incrementar(String clave, long ahora) {
        Ventana actual = ventanas.get(clave);
        if (actual == null || ahora - actual.inicio() >= ventanaNanos) {
            asegurarCapacidad(ahora);
            ventanas.put(clave, new Ventana(ahora, 1));
        } else {
            ventanas.put(clave, new Ventana(actual.inicio(), actual.cantidad() + 1));
        }
    }

    private void asegurarCapacidad(long ahora) {
        if (ventanas.size() < maxOrigenes) {
            return;
        }
        ventanas.values().removeIf(ventana -> ahora - ventana.inicio() >= ventanaNanos);
        Iterator<Map.Entry<String, Ventana>> it = ventanas.entrySet().iterator();
        while (ventanas.size() >= maxOrigenes && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    private String normalizar(String valor) {
        if (valor == null || valor.isBlank()) {
            return "desconocido";
        }
        return valor.trim().toLowerCase(Locale.ROOT);
    }

    private record Ventana(long inicio, int cantidad) {}
}
