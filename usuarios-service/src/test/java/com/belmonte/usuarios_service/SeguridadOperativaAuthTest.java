package com.belmonte.usuarios_service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.belmonte.usuarios_service.model.Persona;
import com.belmonte.usuarios_service.model.Rol;
import com.belmonte.usuarios_service.model.Usuario;
import com.belmonte.usuarios_service.security.LimiteIdentidad;
import com.belmonte.usuarios_service.security.PoliticaPassword;
import com.belmonte.usuarios_service.security.TrustedProxyClientIpResolver;
import com.belmonte.usuarios_service.service.AltaInicialAdminService;
import com.belmonte.usuarios_service.service.InvitacionService;
import com.belmonte.usuarios_service.service.JwtService;
import com.belmonte.usuarios_service.service.RecuperacionPasswordService;
import com.belmonte.usuarios_service.service.RelojBaseDatos;
import com.belmonte.usuarios_service.service.UsuarioService;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
        "jwt.secret=test-seguridad-operativa-jwt-secret-min-32b",
        "internal.api.secret=test-seguridad-operativa-internal-secret-32b",
        "auth.renovacion.ventana-reintento-segundos=45",
        "auth.rate-limit.identidad-por-ip=3",
        "auth.rate-limit.login-por-ip=5",
        "auth.rate-limit.login-por-cuenta=3",
        "spring.datasource.url=jdbc:h2:mem:seguridadoperativa;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class SeguridadOperativaAuthTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private MockMvc mvc;
    @Autowired private UsuarioService usuarios;
    @Autowired private InvitacionService invitaciones;
    @Autowired private RecuperacionPasswordService recuperaciones;
    @Autowired private AltaInicialAdminService altaInicial;
    @Autowired private JwtService jwt;
    @Autowired private ObjectMapper json;
    @MockitoSpyBean private RelojBaseDatos reloj;
    @MockitoBean private JavaMailSender mail;

    private String suffix;
    private long paisId;
    private long tipoId;
    private long rolAdminId;
    private long rolSolicitanteId;

    @BeforeEach
    void preparar() {
        reset(reloj);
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
    void renovarPermiteReintentoDentroDe45sYRevocaDescendienteAlReusarFueraDeVentana() throws Exception {
        String email = "win-" + suffix + "@example.invalid";
        crearUsuario(email, "ClaveSegura1", rolSolicitanteId, 1);

        OffsetDateTime t0 = OffsetDateTime.now(ZoneOffset.UTC).withNano(0);
        doReturn(t0).when(reloj).ahora();
        String tokenInicial = (String) usuarios.iniciarSesion(email, "ClaveSegura1").get("accessToken");

        // Primera renovacion en t0 + 10s
        doReturn(t0.plusSeconds(10)).when(reloj).ahora();
        String primera = mvc.perform(post("/api/auth/renovar")
                        .header("Authorization", "Bearer " + tokenInicial))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String tokenNuevo = json.readTree(primera).get("accessToken").asString();
        String sesionNueva = jwt.parseToken(tokenNuevo, t0.plusSeconds(10).toInstant()).get("sessionId", String.class);

        // Reintento dentro de los 45s (t0 + 54s -> 44s desde revocacion): 200 con mismo reemplazo
        doReturn(t0.plusSeconds(54)).when(reloj).ahora();
        mvc.perform(post("/api/auth/renovar")
                        .header("Authorization", "Bearer " + tokenInicial))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value(tokenNuevo));

        // Reintento fuera de los 45s (t0 + 56s -> 46s desde revocacion): 401 y revoca sesion descendiente activa
        doReturn(t0.plusSeconds(56)).when(reloj).ahora();
        mvc.perform(post("/api/auth/renovar")
                        .header("Authorization", "Bearer " + tokenInicial))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Cache-Control", "no-store"));

        assertEquals(0, jdbc.queryForObject(
                "SELECT activa FROM sesiones_usuario WHERE sesion_id = ?", Integer.class, sesionNueva));

        // El token descendiente ya no debe ser valido tras sospecha de reutilizacion tardia
        mvc.perform(get("/api/auth/sesiones")
                        .header("Authorization", "Bearer " + tokenNuevo))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginRechazaMasDe72BytesUtf8YNoRevelaCuentaDesactivadaNiInexistente() throws Exception {
        String emailActivo = "act-" + suffix + "@example.invalid";
        String emailInactivo = "ina-" + suffix + "@example.invalid";
        crearUsuario(emailActivo, "ClaveSegura1", rolSolicitanteId, 1);
        crearUsuario(emailInactivo, "ClaveSegura1", rolSolicitanteId, 0);

        // > 72 bytes UTF-8 (37 chars 'ñ' = 74 bytes): 400 sin provocar error interno en BCrypt
        mvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "198.51.100.1")
                        .contentType("application/json")
                        .content("{\"email\":\"" + emailActivo + "\",\"password\":\"" + "ñ".repeat(37) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Cache-Control", "no-store"));

        // Payload vacio -> @Valid 400
        mvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "198.51.100.1")
                        .contentType("application/json")
                        .content("{\"email\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest());

        // Mismo 401 y mismo mensaje generico para: inexistente, clave incorrecta y cuenta desactivada
        String respInexistente = mvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "198.51.100.2")
                        .contentType("application/json")
                        .content("{\"email\":\"nadie-" + suffix + "@example.invalid\",\"password\":\"ClaveSegura1\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Correo o contrasena incorrectos"))
                .andReturn().getResponse().getContentAsString();

        String respClaveMala = mvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "198.51.100.3")
                        .contentType("application/json")
                        .content("{\"email\":\"" + emailActivo + "\",\"password\":\"Incorrecta123\"}"))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        String respDesactivada = mvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "198.51.100.4")
                        .contentType("application/json")
                        .content("{\"email\":\"" + emailInactivo + "\",\"password\":\"ClaveSegura1\"}"))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        assertEquals(respInexistente, respClaveMala);
        assertEquals(respInexistente, respDesactivada);
    }

    @Test
    void rateLimitAislaClientesPorXForwardedForConfiableEIgnoraSpoofingDirecto() throws Exception {
        // Dos clientes distintos detras del proxy confiable (127.0.0.1) tienen cuotas independientes
        for (int i = 0; i < 3; i++) {
            mvc.perform(post("/api/auth/recuperacion")
                            .header("X-Forwarded-For", "198.51.100.10")
                            .contentType("application/json")
                            .content("{\"email\":\"uno-" + suffix + "@example.invalid\"}"))
                    .andExpect(status().isAccepted());
        }
        mvc.perform(post("/api/auth/recuperacion")
                        .header("X-Forwarded-For", "198.51.100.10")
                        .contentType("application/json")
                        .content("{\"email\":\"uno-" + suffix + "@example.invalid\"}"))
                .andExpect(status().isTooManyRequests());

        // Otro cliente con distinto X-Forwarded-For NO queda bloqueado
        mvc.perform(post("/api/auth/recuperacion")
                        .header("X-Forwarded-For", "198.51.100.20")
                        .contentType("application/json")
                        .content("{\"email\":\"dos-" + suffix + "@example.invalid\"}"))
                .andExpect(status().isAccepted());

        // Cliente directo desde IP publica NO confiable no puede falsificar X-Forwarded-For
        for (int i = 0; i < 3; i++) {
            int spoof = i + 1;
            mvc.perform(post("/api/auth/recuperacion")
                            .with(req -> {
                                req.setRemoteAddr("203.0.113.50");
                                return req;
                            })
                            .header("X-Forwarded-For", "198.51.100." + (100 + spoof))
                            .contentType("application/json")
                            .content("{\"email\":\"spoof-" + suffix + "@example.invalid\"}"))
                    .andExpect(status().isAccepted());
        }
        mvc.perform(post("/api/auth/recuperacion")
                        .with(req -> {
                            req.setRemoteAddr("203.0.113.50");
                            return req;
                        })
                        .header("X-Forwarded-For", "198.51.100.250")
                        .contentType("application/json")
                        .content("{\"email\":\"spoof-" + suffix + "@example.invalid\"}"))
                .andExpect(status().isTooManyRequests());

        // Rate limit por cuenta en /api/auth/login (limite=3) aun desde IPs distintas
        String targetEmail = "brute-" + suffix + "@example.invalid";
        for (int i = 0; i < 3; i++) {
            mvc.perform(post("/api/auth/login")
                            .header("X-Forwarded-For", "198.51.100." + (30 + i))
                            .contentType("application/json")
                            .content("{\"email\":\"" + targetEmail + "\",\"password\":\"MalaClave123\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "198.51.100.39")
                        .contentType("application/json")
                        .content("{\"email\":\"" + targetEmail.toUpperCase() + "\",\"password\":\"MalaClave123\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void limiteIdentidadUsaDesalojoLruSinDenegacionGlobal() {
        AtomicLong relojNanos = new AtomicLong(1_000_000_000L);
        LimiteIdentidad lim = new LimiteIdentidad(60_000_000_000L, 3, 2, 5, 3, relojNanos::get);

        lim.comprobar("198.51.100.1");
        lim.comprobar("198.51.100.2");
        lim.comprobar("198.51.100.3");
        assertEquals(3, lim.tamanoActual());

        // Al llegar un 4to origen no debe fallar globalmente con 429, sino desalojar el LRU (198.51.100.1)
        assertDoesNotThrow(() -> lim.comprobar("198.51.100.4"));
        assertEquals(3, lim.tamanoActual());

        // Verificar que resolverIpCliente toma la IP no confiable mas a la derecha detras de proxy confiable
        TrustedProxyClientIpResolver resolver = new TrustedProxyClientIpResolver("127.0.0.1,172.16.0.0/12");
        MockHttpServletRequest behindProxy = new MockHttpServletRequest();
        behindProxy.setRemoteAddr("172.18.0.5");
        behindProxy.addHeader("X-Forwarded-For", "1.1.1.1, 198.51.100.77");
        assertEquals("198.51.100.77", resolver.resolverIpCliente(behindProxy));
    }

    @Test
    void politicaPasswordRechazaContrasenasCortasYExcesoDe72BytesEnTodosLosFlujos() throws Exception {
        // 1. Alta directa (UsuarioService.registrarUsuario)
        long personaDirecta = crearPersona("dir" + suffix, "dir-" + suffix + "@example.invalid");
        Usuario nuevo = new Usuario();
        Persona pRef = new Persona();
        pRef.setIdPersona(personaDirecta);
        Rol rRef = new Rol();
        rRef.setIdRol(rolSolicitanteId);
        nuevo.setPersona(pRef);
        nuevo.setRol(rRef);
        nuevo.setPassword("1234567");
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> usuarios.registrarUsuario(nuevo)).getStatusCode().value());
        nuevo.setPassword("ñ".repeat(37));
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> usuarios.registrarUsuario(nuevo)).getStatusCode().value());

        // 2. Activacion por invitacion (InvitacionService.activar y HTTP /api/auth/activar)
        String tokenValido43 = "a".repeat(43);
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> invitaciones.activar(tokenValido43, "corta77")).getStatusCode().value());
        mvc.perform(post("/api/auth/activar")
                        .header("X-Forwarded-For", "198.51.100.91")
                        .contentType("application/json")
                        .content("{\"token\":\"" + tokenValido43 + "\",\"password\":\"corta77\"}"))
                .andExpect(status().isBadRequest());

        // 3. Recuperacion de contrasena (RecuperacionPasswordService.cambiarPassword y HTTP)
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> recuperaciones.cambiarPassword(tokenValido43, "corta77")).getStatusCode().value());
        mvc.perform(post("/api/auth/recuperacion/cambiar")
                        .header("X-Forwarded-For", "198.51.100.92")
                        .contentType("application/json")
                        .content("{\"token\":\"" + tokenValido43 + "\",\"password\":\"corta77\"}"))
                .andExpect(status().isBadRequest());

        // 4. Alta inicial de administrador (PoliticaPassword / AltaInicialAdminService)
        assertThrows(IllegalStateException.class, () -> PoliticaPassword.exigirValidaEnArranque("1234567", "invalida"));
        assertThrows(IllegalStateException.class, () -> PoliticaPassword.exigirValidaEnArranque("ñ".repeat(37), "invalida"));
        assertDoesNotThrow(() -> PoliticaPassword.exigirValidaEnArranque("ClaveValida1", "invalida"));
    }

    private long crearPersona(String documento, String email) {
        jdbc.update("INSERT INTO personas (pais_documento_id, tipo_documento_id, rut_dni, nombre_completo, email, fecha_creacion) "
                + "VALUES (?, ?, ?, 'Usuario Prueba', ?, CURRENT_TIMESTAMP)", paisId, tipoId, documento, email);
        return jdbc.queryForObject("SELECT id_persona FROM personas WHERE email = ?", Long.class, email);
    }

    private long crearUsuario(String email, String password, long rolId, int activo) {
        long personaId = crearPersona(UUID.randomUUID().toString().substring(0, 8), email);
        jdbc.update("INSERT INTO usuarios (persona_id, rol_id, password, activo) VALUES (?, ?, ?, ?)",
                personaId, rolId, new BCryptPasswordEncoder().encode(password), activo);
        return jdbc.queryForObject("SELECT id_usuario FROM usuarios WHERE persona_id = ?", Long.class, personaId);
    }
}
