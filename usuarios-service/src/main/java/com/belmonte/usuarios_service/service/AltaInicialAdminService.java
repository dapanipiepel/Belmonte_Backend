package com.belmonte.usuarios_service.service;

import com.belmonte.usuarios_service.model.Pais;
import com.belmonte.usuarios_service.model.Persona;
import com.belmonte.usuarios_service.model.Rol;
import com.belmonte.usuarios_service.model.TipoDocumento;
import com.belmonte.usuarios_service.model.Usuario;
import com.belmonte.usuarios_service.repository.PaisRepository;
import com.belmonte.usuarios_service.repository.PersonaRepository;
import com.belmonte.usuarios_service.repository.RolRepository;
import com.belmonte.usuarios_service.repository.TipoDocumentoRepository;
import com.belmonte.usuarios_service.repository.UsuarioRepository;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AltaInicialAdminService {
    private static final Logger log = LoggerFactory.getLogger(AltaInicialAdminService.class);
    private static final String ROL_ADMINISTRADOR = "ADMINISTRADOR";
    private static final int MIN_PASSWORD_CHARS = 8;
    private static final int MAX_PASSWORD_BYTES = 72;

    private final UsuarioRepository usuarios;
    private final PersonaRepository personas;
    private final RolRepository roles;
    private final PaisRepository paises;
    private final TipoDocumentoRepository tiposDocumento;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    private final boolean habilitado;
    private final Configuracion configuracion;

    public AltaInicialAdminService(
            UsuarioRepository usuarios,
            PersonaRepository personas,
            RolRepository roles,
            PaisRepository paises,
            TipoDocumentoRepository tiposDocumento,
            @Value("${belmonte.bootstrap.admin.habilitado:false}") boolean habilitado,
            @Value("${belmonte.bootstrap.admin.email:}") String email,
            @Value("${belmonte.bootstrap.admin.password:}") String password,
            @Value("${belmonte.bootstrap.admin.nombre:}") String nombre,
            @Value("${belmonte.bootstrap.admin.rut:}") String rut,
            @Value("${belmonte.bootstrap.admin.pais:Chile}") String pais,
            @Value("${belmonte.bootstrap.admin.tipo-documento:RUT}") String tipoDocumento,
            @Value("${belmonte.bootstrap.admin.telefono:}") String telefono) {
        this.usuarios = usuarios;
        this.personas = personas;
        this.roles = roles;
        this.paises = paises;
        this.tiposDocumento = tiposDocumento;
        this.habilitado = habilitado;
        this.configuracion = new Configuracion(email, password, nombre, rut, pais, tipoDocumento, telefono);
    }

    @Transactional
    public Resultado ejecutarSiCorresponde() {
        return ejecutar(habilitado, configuracion);
    }

    @Transactional
    public Resultado ejecutar(boolean activar, Configuracion cfg) {
        if (!activar) {
            return Resultado.DESHABILITADO;
        }
        if (usuarios.count() > 0) {
            return Resultado.OMITIDO_YA_EXISTEN_USUARIOS;
        }
        if (cfg == null) {
            throw new IllegalStateException("Configuracion de alta inicial de administrador ausente");
        }

        String emailNormalizado = normalizarCorreo(cfg.email());
        validarPassword(cfg.password());
        String nombreNormalizado = validarTextoObligatorio(cfg.nombre(), 100, "nombre");
        String paisNombre = validarTextoObligatorio(cfg.pais(), 100, "pais");
        String codigoTipo = validarTextoObligatorio(cfg.tipoDocumento(), 20, "tipo-documento").toUpperCase(Locale.ROOT);
        String documentoNormalizado = normalizarDocumento(codigoTipo, cfg.rut());
        String telefonoNormalizado = validarTelefonoOpcional(cfg.telefono());

        Pais pais = paises.findByNombrePaisIgnoreCase(paisNombre)
                .orElseGet(() -> {
                    Pais nuevo = new Pais();
                    nuevo.setNombrePais(paisNombre);
                    return paises.save(nuevo);
                });

        TipoDocumento tipo = tiposDocumento.findByCodigoTipoIgnoreCase(codigoTipo)
                .orElseGet(() -> {
                    TipoDocumento nuevo = new TipoDocumento();
                    nuevo.setCodigoTipo(codigoTipo);
                    nuevo.setDescripcion("Documento " + codigoTipo);
                    return tiposDocumento.save(nuevo);
                });

        Rol rolAdmin = roles.findByNombreRol(ROL_ADMINISTRADOR)
                .orElseGet(() -> {
                    Rol nuevo = new Rol();
                    nuevo.setNombreRol(ROL_ADMINISTRADOR);
                    nuevo.setDescripcion("Administrador del sistema");
                    return roles.save(nuevo);
                });

        Persona persona = obtenerOCrearPersona(pais, tipo, documentoNormalizado, nombreNormalizado,
                emailNormalizado, telefonoNormalizado);

        Usuario admin = new Usuario();
        admin.setPersona(persona);
        admin.setRol(rolAdmin);
        admin.setPassword(passwordEncoder.encode(cfg.password()));
        admin.setActivo(1);
        Usuario guardado = usuarios.save(admin);

        log.info("Alta inicial controlada de administrador completada (usuarioId={}, email={})",
                guardado.getIdUsuario(), persona.getEmail());
        return Resultado.CREADO;
    }

    private Persona obtenerOCrearPersona(Pais pais, TipoDocumento tipo, String documentoNormalizado,
                                         String nombre, String email, String telefono) {
        var porEmail = personas.findByEmailIgnoreCase(email);
        if (porEmail.isPresent()) {
            Persona existente = porEmail.get();
            boolean mismoPais = existente.getPaisDocumento().getIdPais().equals(pais.getIdPais());
            boolean mismoTipo = existente.getTipoDocumento().getIdTipoDocumento().equals(tipo.getIdTipoDocumento());
            boolean mismoDoc = NormalizadorPasajero.equivalenDocumentos(
                    tipo.getCodigoTipo(), existente.getRutDni(), documentoNormalizado);
            if (!mismoPais || !mismoTipo || !mismoDoc) {
                throw new IllegalStateException("Persona existente con correo incompatible para alta inicial");
            }
            return existente;
        }
        var porDoc = personas.findByPaisDocumento_IdPaisAndTipoDocumento_IdTipoDocumentoAndRutDni(
                pais.getIdPais(), tipo.getIdTipoDocumento(), documentoNormalizado);
        if (porDoc.isPresent()) {
            Persona existente = porDoc.get();
            if (!NormalizadorPasajero.equivalenCorreos(existente.getEmail(), email)) {
                throw new IllegalStateException("Persona existente con documento incompatible para alta inicial");
            }
            return existente;
        }
        Persona nueva = new Persona();
        nueva.setPaisDocumento(pais);
        nueva.setTipoDocumento(tipo);
        nueva.setRutDni(documentoNormalizado);
        nueva.setNombreCompleto(nombre);
        nueva.setEmail(email);
        nueva.setTelefono(telefono);
        return personas.save(nueva);
    }

    private String normalizarCorreo(String email) {
        try {
            return NormalizadorPasajero.normalizarCorreo(email);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("Correo invalido para alta inicial de administrador");
        }
    }

    private String normalizarDocumento(String codigoTipo, String rut) {
        try {
            return NormalizadorPasajero.normalizarDocumento(codigoTipo, rut);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("Documento invalido para alta inicial de administrador");
        }
    }

    private void validarPassword(String password) {
        if (password == null || password.isBlank() || password.length() < MIN_PASSWORD_CHARS
                || password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new IllegalStateException(
                    "Contrasena de alta inicial invalida (requiere entre 8 caracteres y 72 bytes UTF-8)");
        }
    }

    private String validarTextoObligatorio(String valor, int max, String campo) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalStateException("Campo obligatorio ausente para alta inicial: " + campo);
        }
        String limpio = valor.trim();
        if (limpio.length() > max || limpio.getBytes(StandardCharsets.UTF_8).length > max) {
            throw new IllegalStateException("Campo demasiado largo para alta inicial: " + campo);
        }
        return limpio;
    }

    private String validarTelefonoOpcional(String telefono) {
        if (telefono == null || telefono.isBlank()) {
            return null;
        }
        String limpio = telefono.trim();
        if (limpio.length() > 20 || limpio.getBytes(StandardCharsets.UTF_8).length > 20) {
            throw new IllegalStateException("Telefono demasiado largo para alta inicial");
        }
        return limpio;
    }

    public enum Resultado {
        DESHABILITADO,
        OMITIDO_YA_EXISTEN_USUARIOS,
        CREADO
    }

    public record Configuracion(
            String email,
            String password,
            String nombre,
            String rut,
            String pais,
            String tipoDocumento,
            String telefono) {
        @Override
        public String toString() {
            return "Configuracion[email=" + email + ", nombre=" + nombre + ", pais=" + pais
                    + ", tipoDocumento=" + tipoDocumento + "]";
        }
    }
}
