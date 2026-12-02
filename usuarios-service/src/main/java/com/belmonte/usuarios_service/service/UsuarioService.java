
package com.belmonte.usuarios_service.service;

import com.belmonte.usuarios_service.dto.ConductorResumenResponse;
import com.belmonte.usuarios_service.model.Empresa;
import com.belmonte.usuarios_service.model.Persona;
import com.belmonte.usuarios_service.model.Rol;
import com.belmonte.usuarios_service.model.Usuario;
import com.belmonte.usuarios_service.model.SesionUsuario;
import com.belmonte.usuarios_service.repository.EmpresaRepository;
import com.belmonte.usuarios_service.repository.PersonaRepository;
import com.belmonte.usuarios_service.repository.RolRepository;
import com.belmonte.usuarios_service.repository.UsuarioRepository;
import com.belmonte.usuarios_service.repository.SesionUsuarioRepository;
import com.belmonte.usuarios_service.security.IdentidadSesion;
import com.belmonte.usuarios_service.security.PoliticaPassword;
import com.belmonte.usuarios_service.security.ReutilizacionTokenRotadoException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UsuarioService {

    private static final Logger log = LoggerFactory.getLogger(UsuarioService.class);
    private static final int MAX_PROFUNDIDAD_CADENA_SESION = 50;
    private static final String ERROR_CREDENCIALES = "Correo o contrasena incorrectos";

    private final UsuarioRepository usuarioRepository;
    private final PersonaRepository personaRepository;
    private final RolRepository rolRepository;
    private final EmpresaRepository empresaRepository;
    private final SesionUsuarioRepository sesionUsuarioRepository;
    private final JwtService jwtService;
    private final EntityManager entityManager;
    private final RelojBaseDatos reloj;
    private final PasswordEncoder passwordEncoder;
    private final boolean altaDirectaHabilitada;
    private final long ventanaReintentoRenovacionSegundos;
    private final String dummyPasswordHash;

    public UsuarioService(
            UsuarioRepository usuarioRepository,
            PersonaRepository personaRepository,
            RolRepository rolRepository,
            EmpresaRepository empresaRepository,
            SesionUsuarioRepository sesionUsuarioRepository,
            JwtService jwtService,
            EntityManager entityManager,
            RelojBaseDatos reloj,
            PasswordEncoder passwordEncoder,
            @Value("${belmonte.usuarios.alta-directa-habilitada:false}") boolean altaDirectaHabilitada,
            @Value("${auth.renovacion.ventana-reintento-segundos:45}") long ventanaReintentoRenovacionSegundos) {
        if (ventanaReintentoRenovacionSegundos < 1 || ventanaReintentoRenovacionSegundos > 60) {
            throw new IllegalStateException(
                    "auth.renovacion.ventana-reintento-segundos debe estar entre 1 y 60 segundos");
        }
        this.usuarioRepository = usuarioRepository;
        this.personaRepository = personaRepository;
        this.rolRepository = rolRepository;
        this.empresaRepository = empresaRepository;
        this.sesionUsuarioRepository = sesionUsuarioRepository;
        this.jwtService = jwtService;
        this.entityManager = entityManager;
        this.reloj = reloj;
        this.passwordEncoder = passwordEncoder;
        this.altaDirectaHabilitada = altaDirectaHabilitada;
        this.ventanaReintentoRenovacionSegundos = ventanaReintentoRenovacionSegundos;
        this.dummyPasswordHash = passwordEncoder.encode("belmonte-dummy-password-timing-guard");
    }

    @Transactional
    public Usuario registrarUsuario(Usuario usuario) {

        if (!altaDirectaHabilitada) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Alta directa de usuarios deshabilitada; utilice invitaciones"
            );
        }

        if (usuario.getIdUsuario() != null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "No se permite indicar el ID al registrar un usuario"
            );
        }

        if (usuario.getPersona() == null
                || usuario.getPersona().getIdPersona() == null
                || usuario.getPersona().getIdPersona() <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Debe indicar una persona"
            );
        }

        if (usuario.getRol() == null
                || usuario.getRol().getIdRol() == null
                || usuario.getRol().getIdRol() <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Debe indicar un rol"
            );
        }

        PoliticaPassword.exigirValida(
                usuario.getPassword(),
                "La contrasena debe tener entre 8 caracteres y 72 bytes UTF-8");

        Integer estadoSolicitado = usuario.getActivo();
        if (estadoSolicitado != null && estadoSolicitado != 0 && estadoSolicitado != 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "El estado activo debe ser 0 o 1"
            );
        }

        Persona persona = personaRepository
                .findForUpdate(usuario.getPersona().getIdPersona())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "La persona no existe"
                ));

        Rol rol = rolRepository
                .findById(usuario.getRol().getIdRol())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "El rol no existe"
                ));

        if (usuarioRepository.existsByPersona_IdPersona(persona.getIdPersona())
                || usuarioRepository.existsByPersona_Email(persona.getEmail())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Esta persona ya tiene un usuario registrado"
            );
        }

        usuario.setPersona(persona);
        usuario.setRol(rol);

        usuario.setPassword(
                passwordEncoder.encode(usuario.getPassword())
        );

        usuario.setActivo(estadoSolicitado == null ? 1 : estadoSolicitado);

        return usuarioRepository.save(usuario);
    }

    
public java.util.List<Usuario> listarUsuarios() {
    return usuarioRepository.findAll();
}

    @Transactional
    public Usuario actualizarEmpresa(Long usuarioId, Long empresaId) {
        if (usuarioId == null || usuarioId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Usuario invalido");
        }
        if (empresaId != null && empresaId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Empresa invalida");
        }
        Usuario usuario = usuarioRepository.findForUpdate(usuarioId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));

        if (empresaId == null) {
            usuario.setEmpresa(null);
        } else {
            Empresa empresa = empresaRepository.findById(empresaId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Empresa no encontrada"));
            if (!empresa.isActiva()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Empresa inactiva");
            }
            usuario.setEmpresa(empresa);
        }

        return usuarioRepository.saveAndFlush(usuario);
    }

    @Transactional(readOnly = true)
    public List<ConductorResumenResponse> listarConductoresActivos() {
        return usuarioRepository.findConductoresActivos();
    }

    @Transactional
    public Map<String, Object> iniciarSesion(String email, String password) {
        if (email == null || email.isBlank() || password == null || password.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Debe ingresar correo y contrasena");
        }
        PoliticaPassword.exigirLimiteBytesLogin(password);
        String emailNormalizado = email.trim().toLowerCase(Locale.ROOT);
        Long id = usuarioRepository.findIdByEmail(emailNormalizado).orElse(null);
        if (id == null) {
            passwordEncoder.matches(password, dummyPasswordHash);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, ERROR_CREDENCIALES);
        }
        Usuario usuario = usuarioRepository.findForUpdate(id).orElse(null);
        if (usuario == null) {
            passwordEncoder.matches(password, dummyPasswordHash);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, ERROR_CREDENCIALES);
        }
        entityManager.refresh(usuario, LockModeType.PESSIMISTIC_WRITE);

        boolean passwordValida = passwordEncoder.matches(password, usuario.getPassword());
        boolean cuentaActiva = Integer.valueOf(1).equals(usuario.getActivo());
        if (!passwordValida || !cuentaActiva) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, ERROR_CREDENCIALES);
        }

        return crearRespuestaSesion(usuario, reloj.ahora().toInstant());
    }

    @Transactional(noRollbackFor = ReutilizacionTokenRotadoException.class)
    public Map<String, Object> renovarSesion(IdentidadSesion actor) {
        validarIdentidad(actor);
        Usuario usuario = usuarioRepository.findForUpdate(actor.usuarioId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion invalida"));
        entityManager.refresh(usuario, LockModeType.PESSIMISTIC_WRITE);

        OffsetDateTime ahora = reloj.ahora();
        Instant instanteAhora = ahora.toInstant();
        SesionUsuario sesionActual = sesionUsuarioRepository.findById(actor.sesionId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion invalida"));
        entityManager.refresh(sesionActual);
        if (!Integer.valueOf(1).equals(sesionActual.getActiva())) {
            return recuperarRenovacion(usuario, sesionActual, actor, ahora);
        }

        exigirSesionActualVigente(usuario, actor, instanteAhora);
        String nuevaSesionId = UUID.randomUUID().toString();
        int revocadas = sesionUsuarioRepository.revokeActiveBySesionIdAndUsuarioId(
                actor.sesionId(), actor.usuarioId(), ahora);
        if (revocadas != 1) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion revocada o vencida");
        }
        sesionActual.setActiva(0);
        sesionActual.setFechaRevocacion(ahora);
        Map<String, Object> respuesta = crearRespuestaSesion(usuario, instanteAhora, nuevaSesionId);
        sesionActual.setRenovadaASesionId(nuevaSesionId);
        sesionUsuarioRepository.save(sesionActual);
        return respuesta;
    }

    @Transactional(readOnly = true)
    public List<ResumenSesion> listarSesionesPropias(IdentidadSesion actor) {
        validarIdentidad(actor);
        Usuario usuario = usuarioRepository.findById(actor.usuarioId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion invalida"));
        OffsetDateTime ahora = reloj.ahora();
        Instant instanteAhora = ahora.toInstant();
        if (!Integer.valueOf(1).equals(usuario.getActivo())
                || actor.jwtExpiraEn() == null
                || !actor.jwtExpiraEn().toInstant().isAfter(instanteAhora)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion revocada o vencida");
        }
        boolean actualActiva = sesionUsuarioRepository.findActivaResumen(actor.sesionId())
                .filter(s -> Objects.equals(s.getUsuarioId(), actor.usuarioId()))
                .filter(s -> s.vigenteEn(instanteAhora))
                .isPresent();
        if (!actualActiva) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion revocada o vencida");
        }
        return sesionUsuarioRepository.findResumenVigentesByUsuarioId(actor.usuarioId(), ahora)
                .stream()
                .map(s -> new ResumenSesion(
                        s.getSesionId(),
                        s.getFechaInicio(),
                        s.getFechaExpiracionInstante(),
                        s.getSesionId().equals(actor.sesionId())))
                .toList();
    }

    @Transactional
    public int revocarOtrasSesiones(IdentidadSesion actor) {
        validarIdentidad(actor);
        Usuario usuario = usuarioRepository.findForUpdate(actor.usuarioId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion invalida"));
        entityManager.refresh(usuario, LockModeType.PESSIMISTIC_WRITE);

        OffsetDateTime ahora = reloj.ahora();
        exigirSesionActualVigente(usuario, actor, ahora.toInstant());
        return sesionUsuarioRepository.revokeOthersByUsuarioId(actor.usuarioId(), actor.sesionId(), ahora);
    }

    @Transactional
    public boolean revocarSesionPropia(IdentidadSesion actor, String sesionIdObjetivo) {
        validarIdentidad(actor);
        String objetivo = validarSesionId(sesionIdObjetivo);
        Usuario usuario = usuarioRepository.findForUpdate(actor.usuarioId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion invalida"));
        entityManager.refresh(usuario, LockModeType.PESSIMISTIC_WRITE);

        OffsetDateTime ahora = reloj.ahora();
        exigirSesionActualVigente(usuario, actor, ahora.toInstant());

        sesionUsuarioRepository.findBySesionIdAndUsuario_IdUsuario(objetivo, actor.usuarioId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Sesion no encontrada"));
        return sesionUsuarioRepository.revokeActiveBySesionIdAndUsuarioId(objetivo, actor.usuarioId(), ahora) > 0;
    }

    @Transactional(readOnly = true)
    public List<ResumenSesion> listarSesionesUsuario(Long usuarioId, String sesionActorId) {
        if (usuarioId == null || usuarioId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Usuario invalido");
        }
        if (!usuarioRepository.existsById(usuarioId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado");
        }
        OffsetDateTime ahora = reloj.ahora();
        return sesionUsuarioRepository.findResumenVigentesByUsuarioId(usuarioId, ahora)
                .stream()
                .map(s -> new ResumenSesion(
                        s.getSesionId(),
                        s.getFechaInicio(),
                        s.getFechaExpiracionInstante(),
                        Objects.equals(s.getSesionId(), sesionActorId)))
                .toList();
    }

    @Transactional
    public boolean revocarSesionUsuario(Long usuarioId, String sesionIdObjetivo) {
        if (usuarioId == null || usuarioId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Usuario invalido");
        }
        String objetivo = validarSesionId(sesionIdObjetivo);
        if (usuarioRepository.findForUpdate(usuarioId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado");
        }
        sesionUsuarioRepository.findBySesionIdAndUsuario_IdUsuario(objetivo, usuarioId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Sesion no encontrada"));
        return sesionUsuarioRepository.revokeActiveBySesionIdAndUsuarioId(objetivo, usuarioId, reloj.ahora()) > 0;
    }

    @Transactional
    public int revocarSesiones(Long usuarioId) {
        if (usuarioId == null || usuarioId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Usuario invalido");
        }
        if (usuarioRepository.findForUpdate(usuarioId).isEmpty()) {
            return 0;
        }
        return sesionUsuarioRepository.revokeAllByUsuarioIdWithTimestamp(usuarioId, reloj.ahora());
    }

    @Transactional
    public void cerrarSesion(String sesionId) {
        var usuarioId = sesionUsuarioRepository.findUsuarioIdBySesionId(sesionId).orElse(null);
        if (usuarioId != null && usuarioRepository.findForUpdate(usuarioId).isPresent()) {
            sesionUsuarioRepository.revokeActiveBySesionIdAndUsuarioId(sesionId, usuarioId, reloj.ahora());
        }
    }

    private Map<String, Object> crearRespuestaSesion(Usuario usuario, Instant instanteInicio) {
        return crearRespuestaSesion(usuario, instanteInicio, UUID.randomUUID().toString());
    }

    private Map<String, Object> crearRespuestaSesion(
            Usuario usuario, Instant instanteInicio, String sesionId) {
        LocalDateTime started = LocalDateTime.ofInstant(instanteInicio, ZoneId.systemDefault());
        SesionUsuario session = new SesionUsuario();
        session.setSesionId(sesionId);
        session.setUsuario(usuario);
        session.setFechaInicio(started);
        session.setFechaExpiracion(started.plusNanos(jwtService.getExpirationMillis() * 1_000_000));
        session.setFechaExpiracionInstante(instanteInicio.plusMillis(jwtService.getExpirationMillis())
                .truncatedTo(ChronoUnit.SECONDS).atOffset(ZoneOffset.UTC));
        session.setActiva(1);
        session.setJwtEmitidoEnMs(instanteInicio.toEpochMilli());
        sesionUsuarioRepository.saveAndFlush(session);
        return respuestaSesion(usuario, session);
    }

    private Map<String, Object> respuestaSesion(Usuario usuario, SesionUsuario session) {
        Long emitidoEn = session.getJwtEmitidoEnMs();
        if (emitidoEn == null) {
            throw new IllegalStateException("La sesion no tiene instante de emision JWT");
        }
        String token = jwtService.createToken(usuario.getPersona().getEmail(), usuario.getIdUsuario(),
                session.getSesionId(), List.of(usuario.getRol().getNombreRol()), Instant.ofEpochMilli(emitidoEn));
        Map<String, Object> usuarioMap = new LinkedHashMap<>();
        usuarioMap.put("idUsuario", usuario.getIdUsuario());
        usuarioMap.put("idPersona", usuario.getPersona().getIdPersona());
        usuarioMap.put("nombreCompleto", usuario.getPersona().getNombreCompleto());
        usuarioMap.put("email", usuario.getPersona().getEmail());
        usuarioMap.put("rol", usuario.getRol().getNombreRol());
        usuarioMap.put("activo", usuario.getActivo());
        usuarioMap.put("empresaId", usuario.getEmpresa() != null ? usuario.getEmpresa().getIdEmpresa() : null);
        return Map.of(
                "accessToken", token,
                "tokenType", "Bearer",
                "expiresIn", jwtService.getExpirationMillis() / 1000,
                "usuario", usuarioMap);
    }

    private Map<String, Object> recuperarRenovacion(
            Usuario usuario, SesionUsuario sesionAnterior, IdentidadSesion actor, OffsetDateTime ahoraOffset) {
        Instant ahora = ahoraOffset.toInstant();
        if (!Integer.valueOf(1).equals(usuario.getActivo())
                || actor.jwtExpiraEn() == null
                || !actor.jwtExpiraEn().toInstant().isAfter(ahora)
                || sesionAnterior.getRenovadaASesionId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion revocada o vencida");
        }
        OffsetDateTime revocadaEn = sesionAnterior.getFechaRevocacion();
        boolean dentroDeVentana = revocadaEn != null
                && !ahora.isAfter(revocadaEn.toInstant().plusSeconds(ventanaReintentoRenovacionSegundos));
        if (!dentroDeVentana) {
            int descendientesRevocadas = revocarCadenaDescendiente(
                    usuario.getIdUsuario(), sesionAnterior.getRenovadaASesionId(), ahoraOffset);
            log.warn("Reutilizacion tardia de token rotado rechazada (usuarioId={}, sesionesDescendientesRevocadas={})",
                    usuario.getIdUsuario(), descendientesRevocadas);
            throw new ReutilizacionTokenRotadoException();
        }
        SesionUsuario nueva = sesionUsuarioRepository.findById(sesionAnterior.getRenovadaASesionId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion revocada o vencida"));
        entityManager.refresh(nueva);
        if (!nueva.getUsuario().getIdUsuario().equals(usuario.getIdUsuario())
                || !Integer.valueOf(1).equals(nueva.getActiva())
                || !nueva.vigenteEn(ahora)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion revocada o vencida");
        }
        return respuestaSesion(usuario, nueva);
    }

    private int revocarCadenaDescendiente(Long usuarioId, String siguienteSesionId, OffsetDateTime ahoraOffset) {
        Set<String> visitadas = new HashSet<>();
        String actualId = siguienteSesionId;
        int revocadas = 0;
        while (actualId != null && !actualId.isBlank()
                && visitadas.size() < MAX_PROFUNDIDAD_CADENA_SESION
                && visitadas.add(actualId)) {
            SesionUsuario sesion = sesionUsuarioRepository.findById(actualId).orElse(null);
            if (sesion == null || !Objects.equals(sesion.getUsuario().getIdUsuario(), usuarioId)) {
                break;
            }
            if (Integer.valueOf(1).equals(sesion.getActiva())) {
                revocadas += sesionUsuarioRepository.revokeActiveBySesionIdAndUsuarioId(
                        actualId, usuarioId, ahoraOffset);
            }
            actualId = sesion.getRenovadaASesionId();
        }
        return revocadas;
    }

    private void exigirSesionActualVigente(Usuario usuario, IdentidadSesion actor, Instant instanteAhora) {
        if (!Integer.valueOf(1).equals(usuario.getActivo())
                || actor.jwtExpiraEn() == null
                || !actor.jwtExpiraEn().toInstant().isAfter(instanteAhora)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion revocada o vencida");
        }
        SesionUsuario sesionActual = sesionUsuarioRepository.findById(actor.sesionId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion revocada o vencida"));
        entityManager.refresh(sesionActual);
        if (!Objects.equals(sesionActual.getUsuario().getIdUsuario(), actor.usuarioId())
                || !Integer.valueOf(1).equals(sesionActual.getActiva())
                || !sesionActual.vigenteEn(instanteAhora)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion revocada o vencida");
        }
    }

    private void validarIdentidad(IdentidadSesion actor) {
        if (actor == null || actor.usuarioId() == null || actor.usuarioId() <= 0
                || actor.sesionId() == null || actor.sesionId().isBlank() || actor.sesionId().length() > 36
                || actor.jwtExpiraEn() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion invalida");
        }
    }

    private String validarSesionId(String sesionId) {
        if (sesionId == null || sesionId.isBlank() || sesionId.length() > 36) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Identificador de sesion invalido");
        }
        return sesionId.trim();
    }

    public record ResumenSesion(String sesionId, LocalDateTime fechaInicio,
                                OffsetDateTime fechaExpiracion, boolean actual) {}

}
