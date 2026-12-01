package com.belmonte.vehiculos_service.service;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import com.belmonte.vehiculos_service.model.MarcaVehiculo;
import com.belmonte.vehiculos_service.model.ModeloVehiculo;
import com.belmonte.vehiculos_service.model.TipoVehiculo;
import com.belmonte.vehiculos_service.repository.MarcaVehiculoRepository;
import com.belmonte.vehiculos_service.repository.ModeloVehiculoRepository;
import com.belmonte.vehiculos_service.repository.TipoVehiculoRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CatalogoVehiculosService {

    private static final int MAX_CODIGO_TIPO = 20;
    private static final int MAX_DESCRIPCION_TIPO = 100;
    private static final int MAX_NOMBRE_MARCA = 50;
    private static final int MAX_NOMBRE_MODELO = 50;

    private final TipoVehiculoRepository tipos;
    private final MarcaVehiculoRepository marcas;
    private final ModeloVehiculoRepository modelos;
    private final TransactionTemplate requiresNewTx;

    public record ResultadoResolucion<T>(T entidad, boolean creado) {}

    public CatalogoVehiculosService(TipoVehiculoRepository tipos,
                                    MarcaVehiculoRepository marcas,
                                    ModeloVehiculoRepository modelos,
                                    PlatformTransactionManager transactionManager) {
        this.tipos = tipos;
        this.marcas = marcas;
        this.modelos = modelos;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional(readOnly = true)
    public List<TipoVehiculo> listarTipos() {
        return tipos.findAllOrdered();
    }

    @Transactional(readOnly = true)
    public List<MarcaVehiculo> listarMarcas() {
        return marcas.findAllOrdered();
    }

    @Transactional(readOnly = true)
    public List<ModeloVehiculo> listarModelos(Long marcaId) {
        if (marcaId != null) {
            return modelos.findByMarcaIdOrdered(marcaId);
        }
        return modelos.findAllOrdered();
    }

    public ResultadoResolucion<TipoVehiculo> obtenerOCrearTipo(String codigoRaw, String descripcionRaw) {
        String codigoInput = normalizarTexto(codigoRaw);
        String descripcion = normalizarTexto(descripcionRaw);

        if (descripcion == null && codigoInput == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe indicar el tipo de vehiculo");
        }
        if (descripcion == null) {
            descripcion = codigoInput;
        }
        if (descripcion.length() > MAX_DESCRIPCION_TIPO) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La descripcion del tipo excede el maximo de " + MAX_DESCRIPCION_TIPO + " caracteres");
        }

        Optional<TipoVehiculo> existente = buscarTipoExistente(codigoInput, descripcion);
        if (existente.isPresent()) {
            return new ResultadoResolucion<>(existente.get(), false);
        }

        String codigoBase;
        boolean codigoExplicito = codigoInput != null;
        if (codigoExplicito) {
            codigoBase = normalizarCodigoExplicito(codigoInput);
            if (codigoBase.length() > MAX_CODIGO_TIPO) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "El codigo del tipo excede el maximo de " + MAX_CODIGO_TIPO + " caracteres");
            }
        } else {
            codigoBase = generarCodigoDesdeDescripcion(descripcion);
        }

        final String descripcionFinal = descripcion;
        for (int intento = 0; intento < 20; intento++) {
            String candidato = intento == 0 ? codigoBase : sufijarCodigo(codigoBase, intento + 1);
            if (codigoExplicito && intento > 0) {
                break;
            }
            try {
                TipoVehiculo guardado = requiresNewTx.execute(status ->
                        tipos.saveAndFlush(new TipoVehiculo(candidato, descripcionFinal)));
                return new ResultadoResolucion<>(guardado, true);
            } catch (DataIntegrityViolationException ex) {
                Optional<TipoVehiculo> encontrado = buscarTipoExistente(codigoInput, descripcionFinal);
                if (encontrado.isPresent()) {
                    return new ResultadoResolucion<>(encontrado.get(), false);
                }
                if (codigoExplicito) {
                    throw ex;
                }
            }
        }

        throw new ResponseStatusException(HttpStatus.CONFLICT, "No se pudo registrar el tipo de vehiculo");
    }

    public ResultadoResolucion<MarcaVehiculo> obtenerOCrearMarca(String nombreRaw) {
        String nombre = normalizarTexto(nombreRaw);
        if (nombre == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe indicar la marca del vehiculo");
        }
        if (nombre.length() > MAX_NOMBRE_MARCA) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El nombre de la marca excede el maximo de " + MAX_NOMBRE_MARCA + " caracteres");
        }

        Optional<MarcaVehiculo> existente = marcas.findByNombreNormalized(nombre);
        if (existente.isPresent()) {
            return new ResultadoResolucion<>(existente.get(), false);
        }

        try {
            MarcaVehiculo guardada = requiresNewTx.execute(status ->
                    marcas.saveAndFlush(new MarcaVehiculo(nombre)));
            return new ResultadoResolucion<>(guardada, true);
        } catch (DataIntegrityViolationException ex) {
            return marcas.findByNombreNormalized(nombre)
                    .map(marca -> new ResultadoResolucion<>(marca, false))
                    .orElseThrow(() -> ex);
        }
    }

    public ResultadoResolucion<ModeloVehiculo> obtenerOCrearModelo(Long marcaId, String marcaNombreRaw, String modeloNombreRaw) {
        String nombreModelo = normalizarTexto(modeloNombreRaw);
        if (nombreModelo == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe indicar el modelo del vehiculo");
        }
        if (nombreModelo.length() > MAX_NOMBRE_MODELO) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El nombre del modelo excede el maximo de " + MAX_NOMBRE_MODELO + " caracteres");
        }

        MarcaVehiculo marca = resolverMarca(marcaId, marcaNombreRaw);
        Optional<ModeloVehiculo> existente = modelos.findByMarcaIdAndNombreNormalized(marca.getId(), nombreModelo);
        if (existente.isPresent()) {
            return new ResultadoResolucion<>(existente.get(), false);
        }

        Long marcaIdResuelta = marca.getId();
        try {
            ModeloVehiculo guardado = requiresNewTx.execute(status -> {
                MarcaVehiculo marcaRef = marcas.getReferenceById(marcaIdResuelta);
                return modelos.saveAndFlush(new ModeloVehiculo(marcaRef, nombreModelo));
            });
            ModeloVehiculo recargado = modelos.findByMarcaIdAndNombreNormalized(marcaIdResuelta, nombreModelo)
                    .orElse(guardado);
            return new ResultadoResolucion<>(recargado, true);
        } catch (DataIntegrityViolationException ex) {
            return modelos.findByMarcaIdAndNombreNormalized(marcaIdResuelta, nombreModelo)
                    .map(modelo -> new ResultadoResolucion<>(modelo, false))
                    .orElseThrow(() -> ex);
        }
    }

    public TipoVehiculo resolverTipoParaVehiculo(Long tipoId, String tipoCodigo, String tipoDescripcion) {
        if (tipoId != null) {
            return tipos.findById(tipoId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Tipo de vehiculo no encontrado"));
        }
        if (normalizarTexto(tipoDescripcion) != null || normalizarTexto(tipoCodigo) != null) {
            return obtenerOCrearTipo(tipoCodigo, tipoDescripcion).entidad();
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Debe indicar tipoId o tipo de vehiculo");
    }

    public ModeloVehiculo resolverModeloParaVehiculo(Long modeloId, Long marcaId, String marcaNombre, String modeloNombre) {
        if (modeloId != null) {
            ModeloVehiculo modelo = modelos.findById(modeloId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Modelo de vehiculo no encontrado"));
            if (marcaId != null && !modelo.getMarca().getId().equals(marcaId)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "El modelo no pertenece a la marca indicada");
            }
            return modelo;
        }
        if (normalizarTexto(modeloNombre) != null) {
            return obtenerOCrearModelo(marcaId, marcaNombre, modeloNombre).entidad();
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Debe indicar modeloId o marca y modelo de vehiculo");
    }

    private MarcaVehiculo resolverMarca(Long marcaId, String marcaNombreRaw) {
        if (marcaId != null) {
            return marcas.findById(marcaId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Marca no encontrada"));
        }
        if (normalizarTexto(marcaNombreRaw) != null) {
            return obtenerOCrearMarca(marcaNombreRaw).entidad();
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Debe indicar marcaId o marca de vehiculo");
    }

    private Optional<TipoVehiculo> buscarTipoExistente(String codigoInput, String descripcion) {
        if (codigoInput != null) {
            Optional<TipoVehiculo> porCodigo = tipos.findByCodigoNormalized(normalizarCodigoExplicito(codigoInput));
            if (porCodigo.isPresent()) {
                return porCodigo;
            }
        }
        Optional<TipoVehiculo> porDescripcion = tipos.findByDescripcionNormalized(descripcion);
        if (porDescripcion.isPresent()) {
            return porDescripcion;
        }
        String codigoDerivado = generarCodigoDesdeDescripcion(descripcion);
        return tipos.findByCodigoNormalized(codigoDerivado);
    }

    public static String normalizarTexto(String valor) {
        if (valor == null) {
            return null;
        }
        String limpio = valor.trim().replaceAll("\\s+", " ");
        return limpio.isEmpty() ? null : limpio;
    }

    private static String normalizarCodigoExplicito(String codigo) {
        return codigo.trim().replaceAll("\\s+", "_").toUpperCase(Locale.ROOT);
    }

    private static String generarCodigoDesdeDescripcion(String descripcion) {
        String sinAcentos = Normalizer.normalize(descripcion, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        String codigo = sinAcentos.toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (codigo.isEmpty()) {
            codigo = "TIPO";
        }
        if (codigo.length() > MAX_CODIGO_TIPO) {
            codigo = codigo.substring(0, MAX_CODIGO_TIPO).replaceAll("_+$", "");
            if (codigo.isEmpty()) {
                codigo = "TIPO";
            }
        }
        return codigo;
    }

    private static String sufijarCodigo(String base, int numero) {
        String sufijo = "_" + numero;
        int maxBase = MAX_CODIGO_TIPO - sufijo.length();
        String prefijo = base.length() > maxBase ? base.substring(0, maxBase).replaceAll("_+$", "") : base;
        if (prefijo.isEmpty()) {
            prefijo = "TIPO";
        }
        return prefijo + sufijo;
    }
}
