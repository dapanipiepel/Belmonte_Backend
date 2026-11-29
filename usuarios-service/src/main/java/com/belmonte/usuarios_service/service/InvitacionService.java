package com.belmonte.usuarios_service.service;

import com.belmonte.usuarios_service.model.Invitacion;
import com.belmonte.usuarios_service.model.Persona;
import com.belmonte.usuarios_service.model.Usuario;
import com.belmonte.usuarios_service.repository.InvitacionRepository;
import com.belmonte.usuarios_service.repository.PersonaRepository;
import com.belmonte.usuarios_service.repository.RolRepository;
import com.belmonte.usuarios_service.repository.UsuarioRepository;
import com.belmonte.usuarios_service.security.IdentidadSesion;
import com.belmonte.usuarios_service.security.TokenUtil;
import jakarta.validation.constraints.Email;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InvitacionService {
    private final InvitacionRepository invitaciones;
    private final PersonaRepository personas;
    private final UsuarioRepository usuarios;
    private final RolRepository roles;
    private final TokenUtil tokens;
    private final RelojBaseDatos reloj;
    private final JdbcTemplate jdbc;
    private final jakarta.validation.Validator validator;
    private final PasswordEncoder encoder;

    public InvitacionService(InvitacionRepository invitaciones, PersonaRepository personas,
            UsuarioRepository usuarios, RolRepository roles, TokenUtil tokens, RelojBaseDatos reloj,
            JdbcTemplate jdbc, jakarta.validation.Validator validator, PasswordEncoder encoder) {
        this.invitaciones = invitaciones;
        this.personas = personas;
        this.usuarios = usuarios;
        this.roles = roles;
        this.tokens = tokens;
        this.reloj = reloj;
        this.jdbc = jdbc;
        this.validator = validator;
        this.encoder = encoder;
    }

    @Transactional
    public OffsetDateTime exigirSesionAdminVigente(IdentidadSesion actor) {
        return verificarSesionAdmin(actor).ahora();
    }

    @Transactional
    public Enlace emitir(IdentidadSesion actor, long personaId, long rolId) {
        SesionAdminVerificada verificada = verificarSesionAdmin(actor);
        Usuario creador = verificada.creador();
        OffsetDateTime ahora = verificada.ahora();
        Persona persona = personas.findForUpdate(personaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Persona no encontrada"));
        if (usuarios.existsByPersona_IdPersona(personaId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La persona ya tiene una cuenta");
        }
        String email = persona.getEmail();
        if (email == null || email.isBlank() || !email.equals(email.trim())
                || !validator.validateValue(Correo.class, "email", email).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Correo de persona invalido");
        }
        var rol = roles.findById(rolId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rol no encontrado"));
        String token = tokens.generarTokenSeguro();
        Invitacion invitacion = new Invitacion();
        invitacion.setPersona(persona);
        invitacion.setEmailDestinatario(email);
        invitacion.setRol(rol);
        invitacion.setCreadoPorUsuario(creador);
        invitacion.setTokenHash(tokens.hashTokenSHA256(token));
        invitacion.setFechaCreacion(ahora);
        invitacion.setFechaExpiracion(ahora.plusHours(48));
        Invitacion guardada = invitaciones.save(invitacion);
        return new Enlace(guardada.getIdInvitacion(), email, token, guardada.getFechaExpiracion());
    }

    @Transactional
    public Revocacion revocarPorId(IdentidadSesion actor, long invitacionId) {
        if (invitacionId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invitacion invalida");
        }
        OffsetDateTime ahora = verificarSesionAdmin(actor).ahora();
        Invitacion preliminar = invitaciones.findById(invitacionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invitacion no encontrada"));
        if (preliminar.getPersona() != null) {
            personas.findForUpdate(preliminar.getPersona().getIdPersona());
        }
        Invitacion invitacion = invitaciones.findForUpdate(invitacionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invitacion no encontrada"));
        if (invitacion.isUsada()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La invitacion ya fue utilizada");
        }
        if (!invitacion.isRevocada()) {
            invitacion.setRevocada(true);
            invitacion.setFechaRevocacion(ahora);
        }
        return new Revocacion(invitacion.getIdInvitacion(), true, invitacion.getFechaRevocacion());
    }

    @Transactional
    public int revocarPorPersona(IdentidadSesion actor, long personaId) {
        if (personaId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Persona invalida");
        }
        OffsetDateTime ahora = verificarSesionAdmin(actor).ahora();
        personas.findForUpdate(personaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Persona no encontrada"));
        return invitaciones.revocarPendientesPorPersona(personaId, ahora);
    }

    @Transactional
    public List<ResumenInvitacion> listar(IdentidadSesion actor, Long personaId) {
        if (personaId != null && personaId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Persona invalida");
        }
        OffsetDateTime ahora = verificarSesionAdmin(actor).ahora();
        List<Invitacion> registros;
        if (personaId != null) {
            if (!personas.existsById(personaId)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Persona no encontrada");
            }
            registros = invitaciones.findByPersona_IdPersonaOrderByIdInvitacionDesc(personaId);
        } else {
            registros = invitaciones.findAllByOrderByIdInvitacionDesc();
        }
        ContextoResumen contexto = construirContextoResumen(registros, personaId == null, ahora);
        return registros.stream().map(inv -> mapearResumen(inv, ahora, contexto)).toList();
    }

    @Transactional
    public void activar(String token, String password) {
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}") || password == null || password.isBlank()
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw invalida();
        }
        String hash = tokens.hashTokenSHA256(token);
        Long personaId = invitaciones.findPersonaIdByTokenHash(hash).orElseThrow(this::invalida);
        Persona persona = personas.findForUpdate(personaId).orElseThrow(this::invalida);
        Invitacion invitacion = invitaciones.findByTokenHash(hash).orElseThrow(this::invalida);
        OffsetDateTime ahora = reloj.ahora();
        if (invitacion.isUsada() || invitacion.isRevocada() || ahora.isBefore(invitacion.getFechaCreacion())
                || !ahora.isBefore(invitacion.getFechaExpiracion())
                || !persona.getEmail().equals(invitacion.getEmailDestinatario())
                || !invitaciones.findUltimaIdPorPersona(personaId).orElseThrow(this::invalida)
                        .equals(invitacion.getIdInvitacion())
                || !invitaciones.findUltimaIdPorEmail(persona.getEmail()).orElseThrow(this::invalida)
                        .equals(invitacion.getIdInvitacion())
                || usuarios.existsByPersona_IdPersona(personaId)) {
            throw invalida();
        }
        Usuario usuario = new Usuario();
        usuario.setPersona(persona);
        usuario.setRol(invitacion.getRol());
        usuario.setPassword(encoder.encode(password));
        usuario.setActivo(1);
        usuarios.save(usuario);
        invitacion.setUsada(true);
        invitacion.setFechaUso(ahora);
    }

    private SesionAdminVerificada verificarSesionAdmin(IdentidadSesion actor) {
        if (actor == null || actor.usuarioId() == null || actor.sesionId() == null || actor.jwtExpiraEn() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion invalida");
        }
        Usuario creador = usuarios.findForUpdate(actor.usuarioId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion invalida"));
        OffsetDateTime ahora = reloj.ahora();
        Integer validas = jdbc.queryForObject("""
                SELECT COUNT(*) FROM sesiones_usuario s JOIN usuarios u ON u.id_usuario = s.usuario_id
                JOIN roles r ON r.id_rol = u.rol_id
                WHERE s.sesion_id = ? AND s.usuario_id = ? AND s.activa = 1
                  AND s.fecha_expiracion_instante > ? AND u.activo = 1 AND r.nombre_rol = 'ADMINISTRADOR'
                """, Integer.class, actor.sesionId(), actor.usuarioId(), ahora);
        if (!actor.jwtExpiraEn().isAfter(ahora) || validas == null || validas != 1) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesion invalida");
        }
        return new SesionAdminVerificada(creador, ahora);
    }

    private ContextoResumen construirContextoResumen(List<Invitacion> registros, boolean listadoCompleto,
            OffsetDateTime ahora) {
        Map<Long, Long> ultimaPorPersona = new HashMap<>();
        Map<String, Long> ultimaPorEmail = new HashMap<>();
        Set<Long> personasCandidatas = new HashSet<>();
        Set<String> correosCandidatos = new HashSet<>();

        for (Invitacion inv : registros) {
            Long pId = inv.getPersona() == null ? null : inv.getPersona().getIdPersona();
            if (pId != null) {
                ultimaPorPersona.putIfAbsent(pId, inv.getIdInvitacion());
            }
            if (listadoCompleto) {
                ultimaPorEmail.putIfAbsent(inv.getEmailDestinatario(), inv.getIdInvitacion());
            }
            if (!inv.isUsada() && !inv.isRevocada() && pId != null && ahora.isBefore(inv.getFechaExpiracion())) {
                personasCandidatas.add(pId);
                if (!listadoCompleto) {
                    correosCandidatos.add(inv.getEmailDestinatario());
                }
            }
        }
        for (String email : correosCandidatos) {
            invitaciones.findUltimaIdPorEmail(email).ifPresent(id -> ultimaPorEmail.put(email, id));
        }
        Set<Long> personasConUsuario = personasCandidatas.isEmpty()
                ? Set.of()
                : usuarios.findPersonaIdsConUsuario(personasCandidatas);
        return new ContextoResumen(ultimaPorPersona, ultimaPorEmail, personasConUsuario);
    }

    private ResumenInvitacion mapearResumen(Invitacion inv, OffsetDateTime ahora, ContextoResumen contexto) {
        Long personaId = inv.getPersona() == null ? null : inv.getPersona().getIdPersona();
        String estado;
        if (inv.isUsada()) {
            estado = "USADA";
        } else if (inv.isRevocada()) {
            estado = "REVOCADA";
        } else if (personaId == null) {
            estado = "LEGADA";
        } else if (!ahora.isBefore(inv.getFechaExpiracion())) {
            estado = "VENCIDA";
        } else {
            boolean esUltimaPersona = inv.getIdInvitacion().equals(contexto.ultimaPorPersona().get(personaId));
            boolean mismoCorreo = inv.getPersona().getEmail().equals(inv.getEmailDestinatario());
            boolean esUltimoCorreo = inv.getIdInvitacion().equals(
                    contexto.ultimaPorEmail().get(inv.getEmailDestinatario()));
            boolean yaTieneCuenta = contexto.personasConUsuario().contains(personaId);
            estado = (esUltimaPersona && mismoCorreo && esUltimoCorreo && !yaTieneCuenta)
                    ? "PENDIENTE" : "REEMPLAZADA";
        }
        return new ResumenInvitacion(
                inv.getIdInvitacion(),
                personaId,
                inv.getEmailDestinatario(),
                inv.getRol().getNombreRol(),
                inv.getFechaCreacion(),
                inv.getFechaExpiracion(),
                estado,
                inv.isUsada(),
                inv.getFechaUso(),
                inv.isRevocada(),
                inv.getFechaRevocacion());
    }

    private ResponseStatusException invalida() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enlace o contrasena invalidos");
    }

    private record Correo(@Email String email) {}
    private record SesionAdminVerificada(Usuario creador, OffsetDateTime ahora) {}
    private record ContextoResumen(Map<Long, Long> ultimaPorPersona, Map<String, Long> ultimaPorEmail,
                                   Set<Long> personasConUsuario) {}

    public record Enlace(Long idInvitacion, String email, String token, OffsetDateTime fechaExpiracion) {
        @Override public String toString() {
            return "Enlace[idInvitacion=" + idInvitacion + ", fechaExpiracion=" + fechaExpiracion + "]";
        }
    }

    public record Revocacion(Long idInvitacion, boolean revocada, OffsetDateTime fechaRevocacion) {}

    public record ResumenInvitacion(
            Long idInvitacion,
            Long personaId,
            String emailDestinatario,
            String rol,
            OffsetDateTime fechaCreacion,
            OffsetDateTime fechaExpiracion,
            String estado,
            boolean usada,
            OffsetDateTime fechaUso,
            boolean revocada,
            OffsetDateTime fechaRevocacion) {}
}
