package com.belmonte.usuarios_service.service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ComunaService {
    private static final int MAX_NOMBRE = 100;
    private static final String PAIS_POR_DEFECTO = "Chile";
    private static final String REGION_POR_DEFECTO = "General";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate requiresNewTx;

    public ComunaService(JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional(readOnly = true)
    public List<Comuna> listar() {
        return jdbc.query("""
                SELECT c.id_comuna, c.nombre_comuna, r.id_region, r.nombre_region, r.pais_id
                FROM comunas c JOIN regiones r ON r.id_region = c.region_id
                ORDER BY UPPER(r.nombre_region), UPPER(c.nombre_comuna), c.id_comuna
                """, (rs, row) -> mapear(rs));
    }

    @Transactional(readOnly = true)
    public Optional<Comuna> buscar(Long id) {
        return jdbc.query("""
                SELECT c.id_comuna, c.nombre_comuna, r.id_region, r.nombre_region, r.pais_id
                FROM comunas c JOIN regiones r ON r.id_region = c.region_id
                WHERE c.id_comuna = ?
                """, (rs, row) -> mapear(rs), id).stream().findFirst();
    }

    public ResultadoResolucion obtenerOCrear(String nombreComunaRaw, Long regionId,
                                             String nombreRegionRaw, String nombrePaisRaw) {
        String nombreComuna = normalizarTexto(nombreComunaRaw);
        if (nombreComuna == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe indicar el nombre de la comuna");
        }
        if (nombreComuna.length() > MAX_NOMBRE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El nombre de la comuna excede el maximo de " + MAX_NOMBRE + " caracteres");
        }

        String nombreRegion = normalizarTexto(nombreRegionRaw);
        if (nombreRegion != null && nombreRegion.length() > MAX_NOMBRE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El nombre de la region excede el maximo de " + MAX_NOMBRE + " caracteres");
        }

        String nombrePais = normalizarTexto(nombrePaisRaw);
        if (nombrePais != null && nombrePais.length() > MAX_NOMBRE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El nombre del pais excede el maximo de " + MAX_NOMBRE + " caracteres");
        }

        // Si no se especifico region, reutilizar comuna existente con mismo nombre normalizado
        if (regionId == null && nombreRegion == null) {
            Optional<Comuna> existenteGlobal = buscarPorNombreNormalizado(nombreComuna);
            if (existenteGlobal.isPresent()) {
                return new ResultadoResolucion(existenteGlobal.get(), false);
            }
        }

        Long idRegionResuelta = resolverRegionId(regionId, nombreRegion, nombrePais);
        Optional<Comuna> existenteEnRegion = buscarPorRegionYNombreNormalizado(idRegionResuelta, nombreComuna);
        if (existenteEnRegion.isPresent()) {
            return new ResultadoResolucion(existenteEnRegion.get(), false);
        }

        try {
            Comuna creada = requiresNewTx.execute(status -> {
                jdbc.update("INSERT INTO comunas (region_id, nombre_comuna) VALUES (?, ?)",
                        idRegionResuelta, nombreComuna);
                return buscarPorRegionYNombreNormalizado(idRegionResuelta, nombreComuna)
                        .orElseThrow(() -> new IllegalStateException("No se pudo recuperar la comuna recien creada"));
            });
            return new ResultadoResolucion(creada, true);
        } catch (DataIntegrityViolationException ex) {
            return buscarPorRegionYNombreNormalizado(idRegionResuelta, nombreComuna)
                    .map(comuna -> new ResultadoResolucion(comuna, false))
                    .orElseThrow(() -> ex);
        }
    }

    private Long resolverRegionId(Long regionId, String nombreRegion, String nombrePais) {
        if (regionId != null) {
            if (regionId <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Region invalida");
            }
            List<Long> encontradas = jdbc.queryForList(
                    "SELECT id_region FROM regiones WHERE id_region = ?", Long.class, regionId);
            if (encontradas.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Region no encontrada");
            }
            return encontradas.get(0);
        }

        String regionObjetivo = nombreRegion != null ? nombreRegion : REGION_POR_DEFECTO;
        Long paisId = obtenerOCrearPaisId(nombrePais != null ? nombrePais : PAIS_POR_DEFECTO);

        Optional<Long> existente = buscarRegionId(paisId, regionObjetivo);
        if (existente.isPresent()) {
            return existente.get();
        }

        try {
            return requiresNewTx.execute(status -> {
                jdbc.update("INSERT INTO regiones (pais_id, nombre_region) VALUES (?, ?)",
                        paisId, regionObjetivo);
                return buscarRegionId(paisId, regionObjetivo)
                        .orElseThrow(() -> new IllegalStateException("No se pudo recuperar la region recien creada"));
            });
        } catch (DataIntegrityViolationException ex) {
            return buscarRegionId(paisId, regionObjetivo).orElseThrow(() -> ex);
        }
    }

    private Long obtenerOCrearPaisId(String nombrePais) {
        Optional<Long> existente = buscarPaisId(nombrePais);
        if (existente.isPresent()) {
            return existente.get();
        }
        try {
            return requiresNewTx.execute(status -> {
                jdbc.update("INSERT INTO paises (nombre_pais) VALUES (?)", nombrePais);
                return buscarPaisId(nombrePais)
                        .orElseThrow(() -> new IllegalStateException("No se pudo recuperar el pais recien creado"));
            });
        } catch (DataIntegrityViolationException ex) {
            return buscarPaisId(nombrePais).orElseThrow(() -> ex);
        }
    }

    private Optional<Long> buscarPaisId(String nombrePais) {
        return jdbc.queryForList(
                "SELECT id_pais FROM paises WHERE UPPER(TRIM(nombre_pais)) = UPPER(?) ORDER BY id_pais",
                Long.class, nombrePais).stream().findFirst();
    }

    private Optional<Long> buscarRegionId(Long paisId, String nombreRegion) {
        return jdbc.queryForList(
                "SELECT id_region FROM regiones WHERE pais_id = ? AND UPPER(TRIM(nombre_region)) = UPPER(?) ORDER BY id_region",
                Long.class, paisId, nombreRegion).stream().findFirst();
    }

    private Optional<Comuna> buscarPorNombreNormalizado(String nombreComuna) {
        return jdbc.query("""
                SELECT c.id_comuna, c.nombre_comuna, r.id_region, r.nombre_region, r.pais_id
                FROM comunas c JOIN regiones r ON r.id_region = c.region_id
                WHERE UPPER(TRIM(c.nombre_comuna)) = UPPER(?)
                ORDER BY c.id_comuna
                """, (rs, row) -> mapear(rs), nombreComuna).stream().findFirst();
    }

    private Optional<Comuna> buscarPorRegionYNombreNormalizado(Long regionId, String nombreComuna) {
        return jdbc.query("""
                SELECT c.id_comuna, c.nombre_comuna, r.id_region, r.nombre_region, r.pais_id
                FROM comunas c JOIN regiones r ON r.id_region = c.region_id
                WHERE c.region_id = ? AND UPPER(TRIM(c.nombre_comuna)) = UPPER(?)
                ORDER BY c.id_comuna
                """, (rs, row) -> mapear(rs), regionId, nombreComuna).stream().findFirst();
    }

    public static String normalizarTexto(String valor) {
        if (valor == null) {
            return null;
        }
        String limpio = valor.trim().replaceAll("\\s+", " ");
        return limpio.isEmpty() ? null : limpio;
    }

    private Comuna mapear(ResultSet rs) throws SQLException {
        return new Comuna(rs.getLong("id_comuna"), rs.getString("nombre_comuna"),
                rs.getLong("id_region"), rs.getString("nombre_region"), rs.getLong("pais_id"));
    }

    public record Comuna(Long idComuna, String nombreComuna, Long idRegion, String nombreRegion, Long idPais) {}

    public record ResultadoResolucion(Comuna comuna, boolean creada) {}
}
