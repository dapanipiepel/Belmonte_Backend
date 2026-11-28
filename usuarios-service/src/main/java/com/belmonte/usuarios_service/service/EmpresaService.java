package com.belmonte.usuarios_service.service;

import com.belmonte.usuarios_service.dto.EmpresaRequest;
import com.belmonte.usuarios_service.model.Empresa;
import com.belmonte.usuarios_service.repository.EmpresaRepository;
import jakarta.persistence.criteria.Predicate;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EmpresaService {
    public static final int TAMANO_DEFECTO = 20;
    public static final int TAMANO_MAXIMO = 50;
    private static final int MAX_FILTRO_TEXTO = 150;
    private static final int MAX_FILTRO_RUT = 20;
    private static final Sort ORDEN_LISTADO = Sort.by(
            Sort.Order.asc("razonSocial"),
            Sort.Order.asc("idEmpresa"));

    private final EmpresaRepository empresas;
    private final JdbcTemplate jdbc;

    public EmpresaService(EmpresaRepository empresas, JdbcTemplate jdbc) {
        this.empresas = empresas;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<Empresa> listar() {
        return empresas.findAllByOrderByRazonSocialAscIdEmpresaAsc();
    }

    @Transactional(readOnly = true)
    public List<Empresa> listar(String q, String rut, String razonSocial) {
        Specification<Empresa> filtro = crearFiltro(q, rut, razonSocial);
        if (filtro == null) {
            return empresas.findAllByOrderByRazonSocialAscIdEmpresaAsc();
        }
        return empresas.findAll(filtro, ORDEN_LISTADO);
    }

    @Transactional(readOnly = true)
    public Page<Empresa> listarPaginado(String q, String rut, String razonSocial, int pagina, int tamano) {
        if (pagina < 0 || tamano < 1 || tamano > TAMANO_MAXIMO) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Parametros de paginacion invalidos");
        }
        Specification<Empresa> filtro = crearFiltro(q, rut, razonSocial);
        PageRequest pageable = PageRequest.of(pagina, tamano, ORDEN_LISTADO);
        return filtro == null ? empresas.findAll(pageable) : empresas.findAll(filtro, pageable);
    }

    @Transactional(readOnly = true)
    public Empresa buscar(Long id) {
        return empresas.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Empresa no encontrada"));
    }

    @Transactional
    public Empresa crear(EmpresaRequest request) {
        String rutNormalizado = normalizarRut(request.rutEmpresa());
        try {
            var clave = new GeneratedKeyHolder();
            jdbc.update(connection -> {
                var statement = connection.prepareStatement("""
                        INSERT INTO empresas (rut_empresa, razon_social, telefono, email)
                        VALUES (?, ?, ?, ?)
                        """, new String[] {"ID_EMPRESA"});
                statement.setString(1, rutNormalizado);
                statement.setString(2, request.razonSocial().trim());
                statement.setString(3, opcional(request.telefono()));
                statement.setString(4, opcional(request.email()));
                return statement;
            }, clave);
            Number id = clave.getKey();
            if (id == null) {
                throw new IllegalStateException("No se obtuvo el identificador de la empresa creada");
            }
            return empresas.findById(id.longValue()).orElseThrow(() ->
                    new IllegalStateException("No se encontro la empresa creada"));
        } catch (DataIntegrityViolationException | UncategorizedSQLException exception) {
            if (esRutDuplicado(exception)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "RUT de empresa ya registrado");
            }
            if (excedeLongitud(exception)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Campo de empresa demasiado largo para la base de datos");
            }
            throw exception;
        }
    }

    private String normalizarRut(String rut) {
        try {
            return RutChileno.normalizarYValidar(rut);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "RUT de empresa invalido");
        }
    }

    private Specification<Empresa> crearFiltro(String q, String rut, String razonSocial) {
        String qLimpio = validarFiltro(q, MAX_FILTRO_TEXTO);
        String rutLimpio = validarFiltro(rut, MAX_FILTRO_RUT);
        String razonLimpia = validarFiltro(razonSocial, MAX_FILTRO_TEXTO);
        if (qLimpio == null && rutLimpio == null && razonLimpia == null) {
            return null;
        }
        return (root, query, cb) -> {
            List<Predicate> predicados = new ArrayList<>();
            if (qLimpio != null) {
                String patronTexto = patronLike(qLimpio);
                Predicate porRazon = cb.like(cb.lower(root.get("razonSocial")), patronTexto, '!');
                String qRut = RutChileno.limpiarParaBusqueda(qLimpio);
                if (!qRut.isEmpty()) {
                    Predicate porRut = cb.like(cb.lower(root.get("rutEmpresa")), patronLike(qRut), '!');
                    predicados.add(cb.or(porRazon, porRut));
                } else {
                    predicados.add(porRazon);
                }
            }
            if (rutLimpio != null) {
                String rutBusqueda = RutChileno.limpiarParaBusqueda(rutLimpio);
                String criterio = rutBusqueda.isEmpty() ? rutLimpio : rutBusqueda;
                predicados.add(cb.like(cb.lower(root.get("rutEmpresa")), patronLike(criterio), '!'));
            }
            if (razonLimpia != null) {
                predicados.add(cb.like(cb.lower(root.get("razonSocial")), patronLike(razonLimpia), '!'));
            }
            return cb.and(predicados.toArray(Predicate[]::new));
        };
    }

    private String validarFiltro(String valor, int maxLongitud) {
        if (valor == null) {
            return null;
        }
        String trimmed = valor.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > maxLongitud) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Filtro de empresa demasiado largo");
        }
        return trimmed;
    }

    private String patronLike(String valor) {
        String escapado = valor.toLowerCase(Locale.ROOT)
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
        return "%" + escapado + "%";
    }

    private String opcional(String valor) {
        return valor == null || valor.isBlank() ? null : valor.trim();
    }

    private boolean esRutDuplicado(Throwable error) {
        for (Throwable causa = error; causa != null; causa = causa.getCause()) {
            if (causa instanceof SQLException sql
                    && (sql.getErrorCode() == 1 || "23505".equals(sql.getSQLState()))
                    && sql.getMessage() != null
                    && sql.getMessage().toUpperCase(Locale.ROOT).contains("UQ_EMPRESAS_RUT")) {
                return true;
            }
        }
        return false;
    }

    private boolean excedeLongitud(Throwable error) {
        for (Throwable causa = error; causa != null; causa = causa.getCause()) {
            if (causa instanceof SQLException sql
                    && (sql.getErrorCode() == 12899 || "22001".equals(sql.getSQLState()))) {
                return true;
            }
        }
        return false;
    }
}
