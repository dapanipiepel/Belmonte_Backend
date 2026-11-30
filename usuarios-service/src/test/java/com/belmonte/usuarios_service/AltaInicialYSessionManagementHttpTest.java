package com.belmonte.usuarios_service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.belmonte.usuarios_service.service.AltaInicialAdminService;
import com.belmonte.usuarios_service.service.JwtService;
import com.belmonte.usuarios_service.service.UsuarioService;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
        "jwt.secret=test-jwt-secret-not-for-deployment",
        "internal.api.secret=test-internal-api-secret-minimum-32-bytes",
        "spring.datasource.url=jdbc:h2:mem:gestionidentidadtest;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class AltaInicialYSessionManagementHttpTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private MockMvc mvc;
    @Autowired private UsuarioService usuarios;
    @Autowired private JwtService jwt;
    @Autowired private AltaInicialAdminService altaInicial;
    @Autowired private ObjectMapper json;
    @MockitoBean private JavaMailSender mail;

    private long paisId;
    private long tipoId;
    private long rolAdminId;
    private long rolSolicitanteId;
    private String suffix;

    @BeforeEach
    void preparar() {
        suffix = UUID.randomUUID().toString().substring(0, 8);
        jdbc.update("INSERT INTO paises (nombre_pais) VALUES (?)", "Pais " + suffix);
        jdbc.update("INSERT INTO tipos_documento (codigo_tipo) VALUES (?)", suffix);
        paisId = jdbc.queryForObject("SELECT id_pais FROM paises WHERE nombre_pais = ?", Long.class, "Pais " + suffix);
        tipoId = jdbc.queryForObject("SELECT id_tipo_documento FROM tipos_documento WHERE codigo_tipo = ?", Long.class, suffix);
        for (String nombre : List.of("ADMINISTRADOR", "SOLICITANTE")) {
            if (jdbc.queryForObject("SELECT COUNT(*) FROM roles WHERE nombre_rol = ?", Integer.class, nombre) == 0) {
                jdbc.update("INSERT INTO roles (nombre_rol) VALUES (?)", nombre);
            }
        }
        rolAdminId = jdbc.queryForObject("SELECT id_rol FROM roles WHERE nombre_rol = 'ADMINISTRADOR'", Long.class);
        rolSolicitanteId = jdbc.queryForObject("SELECT id_rol FROM roles WHERE nombre_rol = 'SOLICITANTE'", Long.class);
    }

    @Test
    void renovarRotaSesionYRechazaTokenAnteriorYConcurrente() throws Exception {
        String email = "ren-" + suffix + "@example.invalid";
        long usuarioId = crearUsuario(email, "password", rolSolicitanteId);
        String tokenInicial = (String) usuarios.iniciarSesion(email, "password").get("accessToken");
        String sesionInicial = jwt.parseToken(tokenInicial).get("sessionId", String.class);

        var respuesta = mvc.perform(post("/api/auth/renovar")
                        .header("Authorization", "Bearer " + tokenInicial))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.usuario.idUsuario").value(usuarioId))
                .andReturn().getResponse().getContentAsString();

        String tokenNuevo = json.readTree(respuesta).get("accessToken").asString();
        String sesionNueva = jwt.parseToken(tokenNuevo).get("sessionId", String.class);
        assertNotEquals(sesionInicial, sesionNueva);
        assertEquals(0, jdbc.queryForObject("SELECT activa FROM sesiones_usuario WHERE sesion_id = ?",
                Integer.class, sesionInicial));
        assertNotNull(jdbc.queryForObject("SELECT fecha_revocacion FROM sesiones_usuario WHERE sesion_id = ?",
                java.time.OffsetDateTime.class, sesionInicial));
        assertEquals(1, jdbc.queryForObject("SELECT activa FROM sesiones_usuario WHERE sesion_id = ?",
                Integer.class, sesionNueva));

        // El reintento de renovacion devuelve el mismo reemplazo; otras rutas siguen rechazando el token anterior.
        mvc.perform(post("/api/auth/renovar").header("Authorization", "Bearer " + tokenInicial))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value(tokenNuevo));
        mvc.perform(get("/api/auth/sesiones").header("Authorization", "Bearer " + tokenInicial))
                .andExpect(status().isUnauthorized());

        // Concurrencia: dos renovaciones simultaneas con el mismo token devuelven el mismo reemplazo.
        record RespuestaRenovacion(int estado, String token) {}
        CountDownLatch inicio = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var tarea = (java.util.concurrent.Callable<RespuestaRenovacion>) () -> {
                inicio.await();
                var response = mvc.perform(post("/api/auth/renovar")
                                .header("Authorization", "Bearer " + tokenNuevo))
                        .andReturn().getResponse();
                return new RespuestaRenovacion(response.getStatus(),
                        json.readTree(response.getContentAsString()).get("accessToken").asString());
            };
            var primera = executor.submit(tarea);
            var segunda = executor.submit(tarea);
            inicio.countDown();
            var respuestas = List.of(primera.get(20, TimeUnit.SECONDS), segunda.get(20, TimeUnit.SECONDS));
            assertEquals(List.of(200, 200), respuestas.stream()
                    .map(RespuestaRenovacion::estado).sorted().toList());
            assertEquals(respuestas.get(0).token(), respuestas.get(1).token());
        }
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM sesiones_usuario WHERE usuario_id = ? AND activa = 1",
                Integer.class, usuarioId));
    }

    @Test
    void gestionDeSesionesPropiasYAdministrativas() throws Exception {
        String adminEmail = "adm-" + suffix + "@example.invalid";
        String userEmail = "usr-" + suffix + "@example.invalid";
        long adminId = crearUsuario(adminEmail, "password", rolAdminId);
        long userId = crearUsuario(userEmail, "password", rolSolicitanteId);

        String adminToken = (String) usuarios.iniciarSesion(adminEmail, "password").get("accessToken");
        String token1 = (String) usuarios.iniciarSesion(userEmail, "password").get("accessToken");
        String token2 = (String) usuarios.iniciarSesion(userEmail, "password").get("accessToken");
        String token3 = (String) usuarios.iniciarSesion(userEmail, "password").get("accessToken");
        String sesion1 = jwt.parseToken(token1).get("sessionId", String.class);
        String sesion2 = jwt.parseToken(token2).get("sessionId", String.class);
        String sesion3 = jwt.parseToken(token3).get("sessionId", String.class);
        String adminSesion = jwt.parseToken(adminToken).get("sessionId", String.class);

        // Usuario lista sus 3 sesiones activas
        mvc.perform(get("/api/auth/sesiones").header("Authorization", "Bearer " + token1))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.sesionActualId").value(sesion1))
                .andExpect(jsonPath("$.sesiones.length()").value(3));

        // No puede revocar sesion de otro usuario (404 sin revelar existencia)
        mvc.perform(delete("/api/auth/sesiones/{id}", adminSesion).header("Authorization", "Bearer " + token1))
                .andExpect(status().isNotFound());

        // Usuario revoca una sesion propia puntual (sesion2)
        mvc.perform(delete("/api/auth/sesiones/{id}", sesion2).header("Authorization", "Bearer " + token1))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.sesionId").value(sesion2))
                .andExpect(jsonPath("$.revocada").value(true));
        mvc.perform(get("/api/auth/sesiones").header("Authorization", "Bearer " + token2))
                .andExpect(status().isUnauthorized());

        // Usuario revoca las demas sesiones conservando sesion1 (revoca sesion3)
        mvc.perform(post("/api/auth/sesiones/revocar-otras").header("Authorization", "Bearer " + token1))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.sesionActualId").value(sesion1))
                .andExpect(jsonPath("$.sesionesRevocadas").value(1));
        mvc.perform(get("/api/auth/sesiones").header("Authorization", "Bearer " + token3))
                .andExpect(status().isUnauthorized());

        // Solicitante no puede acceder a gestion administrativa de sesiones
        mvc.perform(get("/api/usuarios/{id}/sesiones", userId).header("Authorization", "Bearer " + token1))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/usuarios/{id}/sesiones/{s}", userId, sesion1)
                        .header("Authorization", "Bearer " + token1))
                .andExpect(status().isForbidden());

        // Admin lista sesiones activas del usuario (queda 1: sesion1) y la revoca puntualmente
        mvc.perform(get("/api/usuarios/{id}/sesiones", userId).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.usuarioId").value(userId))
                .andExpect(jsonPath("$.sesiones.length()").value(1))
                .andExpect(jsonPath("$.sesiones[0].sesionId").value(sesion1));
        mvc.perform(delete("/api/usuarios/{id}/sesiones/{s}", userId, sesion1)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usuarioId").value(userId))
                .andExpect(jsonPath("$.sesionId").value(sesion1))
                .andExpect(jsonPath("$.revocada").value(true));
        mvc.perform(get("/api/auth/sesiones").header("Authorization", "Bearer " + token1))
                .andExpect(status().isUnauthorized());

        // 404 para usuario inexistente
        mvc.perform(get("/api/usuarios/99999999/sesiones").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
        assertTrue(adminId > 0);
    }

    @Test
    void invitacionSePuedeListarYRevocarPorIdYPorPersona() throws Exception {
        String adminEmail = "invadm-" + suffix + "@example.invalid";
        crearUsuario(adminEmail, "password", rolAdminId);
        String adminToken = "Bearer " + usuarios.iniciarSesion(adminEmail, "password").get("accessToken");
        long persona1 = crearPersona("p1-" + suffix, "inv1-" + suffix + "@example.invalid");
        long persona2 = crearPersona("p2-" + suffix, "inv2-" + suffix + "@example.invalid");

        var res1 = mvc.perform(post("/api/invitaciones").header("Authorization", adminToken)
                        .contentType("application/json")
                        .content("{\"personaId\":" + persona1 + ",\"rolId\":" + rolSolicitanteId + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.idInvitacion").isNumber())
                .andExpect(jsonPath("$.fechaExpiracion").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        long idInv1 = json.readTree(res1).get("idInvitacion").longValue();
        String token1 = ultimoTokenEnviado();

        // Listar invitaciones por persona muestra PENDIENTE y no expone tokenHash
        var listado = mvc.perform(get("/api/invitaciones").param("personaId", Long.toString(persona1))
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$[0].idInvitacion").value(idInv1))
                .andExpect(jsonPath("$[0].estado").value("PENDIENTE"))
                .andExpect(jsonPath("$[0].tokenHash").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        assertFalse(listado.contains(token1));

        // Revocar por ID impide activacion y es idempotente
        mvc.perform(post("/api/invitaciones/{id}/revocar", idInv1).header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.idInvitacion").value(idInv1))
                .andExpect(jsonPath("$.revocada").value(true))
                .andExpect(jsonPath("$.fechaRevocacion").isNotEmpty());
        mvc.perform(post("/api/invitaciones/{id}/revocar", idInv1).header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revocada").value(true));
        mvc.perform(post("/api/auth/activar").contentType("application/json")
                        .content("{\"token\":\"" + token1 + "\",\"password\":\"ClaveSegura123\"}"))
                .andExpect(status().isBadRequest());

        // Nueva invitacion para persona2, revocada por persona -> bloquea activacion
        mvc.perform(post("/api/invitaciones").header("Authorization", adminToken)
                        .contentType("application/json")
                        .content("{\"personaId\":" + persona2 + ",\"rolId\":" + rolSolicitanteId + "}"))
                .andExpect(status().isCreated());
        String token2 = ultimoTokenEnviado();
        mvc.perform(post("/api/invitaciones/personas/{id}/revocar", persona2).header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.personaId").value(persona2))
                .andExpect(jsonPath("$.invitacionesRevocadas").value(1));
        mvc.perform(post("/api/auth/activar").contentType("application/json")
                        .content("{\"token\":\"" + token2 + "\",\"password\":\"ClaveSegura123\"}"))
                .andExpect(status().isBadRequest());

        // Invitacion ya activada devuelve 409 al intentar revocarla
        var res3 = mvc.perform(post("/api/invitaciones").header("Authorization", adminToken)
                        .contentType("application/json")
                        .content("{\"personaId\":" + persona2 + ",\"rolId\":" + rolSolicitanteId + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long idInv3 = json.readTree(res3).get("idInvitacion").longValue();
        String token3 = ultimoTokenEnviado();
        mvc.perform(post("/api/auth/activar").contentType("application/json")
                        .content("{\"token\":\"" + token3 + "\",\"password\":\"ClaveSegura123\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/invitaciones/{id}/revocar", idInv3).header("Authorization", adminToken))
                .andExpect(status().isConflict());
    }

    @Test
    void correoDePruebaValidaPermisosEntradaYErroresSmtp() throws Exception {
        String adminEmail = "mailadm-" + suffix + "@example.invalid";
        String solEmail = "mailsol-" + suffix + "@example.invalid";
        crearUsuario(adminEmail, "password", rolAdminId);
        crearUsuario(solEmail, "password", rolSolicitanteId);
        String adminToken = "Bearer " + usuarios.iniciarSesion(adminEmail, "password").get("accessToken");
        String solToken = "Bearer " + usuarios.iniciarSesion(solEmail, "password").get("accessToken");

        mvc.perform(post("/api/usuarios/correo-prueba").contentType("application/json")
                        .content("{\"email\":\"destino@example.invalid\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/usuarios/correo-prueba").header("Authorization", solToken)
                        .contentType("application/json")
                        .content("{\"email\":\"destino@example.invalid\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/usuarios/correo-prueba").header("Authorization", adminToken)
                        .contentType("application/json")
                        .content("{\"email\":\"correo-invalido\"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/usuarios/correo-prueba").header("Authorization", adminToken)
                        .contentType("application/json")
                        .content("{\"email\":\"  Destino.Prueba@Example.Invalid  \"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.mensaje").value("Correo de prueba enviado"))
                .andExpect(jsonPath("$.destinatario").value("destino.prueba@example.invalid"));

        var captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail, atLeastOnce()).send(captor.capture());
        SimpleMailMessage enviado = captor.getAllValues().getLast();
        assertArrayEquals(new String[]{"destino.prueba@example.invalid"}, enviado.getTo());
        assertEquals("Correo de prueba Belmonte", enviado.getSubject());
        assertTrue(enviado.getText().contains("SMTP"));

        doThrow(new MailSendException("fallo smtp")).when(mail).send(any(SimpleMailMessage.class));
        mvc.perform(post("/api/usuarios/correo-prueba").header("Authorization", adminToken)
                        .contentType("application/json")
                        .content("{\"email\":\"destino@example.invalid\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void altaDirectaValidaPassword72BytesYEstadoActivo() throws Exception {
        String adminEmail = "regadm-" + suffix + "@example.invalid";
        crearUsuario(adminEmail, "password", rolAdminId);
        String adminToken = "Bearer " + usuarios.iniciarSesion(adminEmail, "password").get("accessToken");
        long persona = crearPersona("regp-" + suffix, "regp-" + suffix + "@example.invalid");

        // Contrasena > 72 bytes UTF-8 -> 400
        String passwordLarga = "ñ".repeat(37);
        mvc.perform(post("/api/usuarios").header("Authorization", adminToken)
                        .contentType("application/json")
                        .content("{\"persona\":{\"idPersona\":" + persona + "},\"rol\":{\"idRol\":" + rolSolicitanteId
                                + "},\"password\":\"" + passwordLarga + "\"}"))
                .andExpect(status().isBadRequest());

        // Estado activo invalido -> 400
        mvc.perform(post("/api/usuarios").header("Authorization", adminToken)
                        .contentType("application/json")
                        .content("{\"persona\":{\"idPersona\":" + persona + "},\"rol\":{\"idRol\":" + rolSolicitanteId
                                + "},\"password\":\"Clave123\",\"activo\":2}"))
                .andExpect(status().isBadRequest());

        // Respeta activo = 0 y devuelve Cache-Control: no-store
        mvc.perform(post("/api/usuarios").header("Authorization", adminToken)
                        .contentType("application/json")
                        .content("{\"persona\":{\"idPersona\":" + persona + "},\"rol\":{\"idRol\":" + rolSolicitanteId
                                + "},\"password\":\"Clave123\",\"activo\":0}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.activo").value(0));

        // Bootstrap ya omitido cuando existen usuarios
        assertEquals(AltaInicialAdminService.Resultado.OMITIDO_YA_EXISTEN_USUARIOS,
                altaInicial.ejecutar(true, null));
    }

    private String ultimoTokenEnviado() {
        var captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail, atLeastOnce()).send(captor.capture());
        String texto = captor.getAllValues().getLast().getText();
        var matcher = Pattern.compile("[?&]token=([A-Za-z0-9_-]{43})").matcher(texto);
        assertTrue(matcher.find());
        return matcher.group(1);
    }

    private long crearPersona(String documento, String email) {
        jdbc.update("INSERT INTO personas (pais_documento_id, tipo_documento_id, rut_dni, nombre_completo, email, fecha_creacion) "
                + "VALUES (?, ?, ?, 'Persona Prueba', ?, CURRENT_TIMESTAMP)", paisId, tipoId, documento, email);
        return jdbc.queryForObject("SELECT id_persona FROM personas WHERE email = ?", Long.class, email);
    }

    private long crearUsuario(String email, String password, long rolId) {
        long personaId = crearPersona("DOC-" + UUID.randomUUID().toString().substring(0, 8), email);
        jdbc.update("INSERT INTO usuarios (persona_id, rol_id, password, activo) VALUES (?, ?, ?, 1)",
                personaId, rolId, new BCryptPasswordEncoder().encode(password));
        return jdbc.queryForObject("SELECT id_usuario FROM usuarios WHERE persona_id = ?", Long.class, personaId);
    }
}
