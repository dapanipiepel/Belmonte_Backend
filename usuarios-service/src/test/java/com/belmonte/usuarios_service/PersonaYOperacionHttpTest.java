package com.belmonte.usuarios_service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.belmonte.usuarios_service.controller.IdentidadController;
import com.belmonte.usuarios_service.dto.PersonaDetalle;
import com.belmonte.usuarios_service.dto.PersonaResumen;
import com.belmonte.usuarios_service.service.AltaInicialAdminService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
        "jwt.secret=test-jwt-secret-not-for-deployment",
        "internal.api.secret=test-internal-api-secret-minimum-32-bytes",
        "spring.datasource.url=jdbc:h2:mem:personasoperacion;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class PersonaYOperacionHttpTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;

    @BeforeEach
    void limpiar() {
        jdbc.update("DELETE FROM auditoria_busqueda_pasajeros");
        jdbc.update("DELETE FROM operaciones_pasajero");
        jdbc.update("DELETE FROM operaciones_empresa");
        jdbc.update("DELETE FROM operaciones_cambio_usuario");
        jdbc.update("DELETE FROM invitaciones");
        jdbc.update("DELETE FROM recuperaciones_password");
        jdbc.update("DELETE FROM sesiones_usuario");
        jdbc.update("DELETE FROM pasajeros");
        jdbc.update("DELETE FROM usuarios");
        jdbc.update("DELETE FROM personas");
    }

    @Test
    void listadoPersonasOcultaCamposSensiblesSoportaFiltrosYPaginacionCompatible() throws Exception {
        String admin = iniciarSesion("ADMINISTRADOR", "Admin Uno", "11111111-1", "admin@example.invalid", "+56910000001");
        String solicitante = iniciarSesion("SOLICITANTE", "Solicitante Uno", "22222222-2", "sol@example.invalid", "+56910000002");
        String conductor = iniciarSesion("CONDUCTOR", "Conductor Uno", "33333333-3", "cond@example.invalid", "+56910000003");

        long paisChile = asegurarPais("Chile Personas");
        long paisPeru = asegurarPais("Peru Personas");
        long tipoRut = asegurarTipoDocumento("RUT_P");
        long tipoPas = asegurarTipoDocumento("PAS_P");

        long idAna = insertarPersona(paisChile, tipoRut, "12.345.678-5", "Ana 100%_Control", "ana.control@example.invalid", "+56988887777");
        long idBruno = insertarPersona(paisPeru, tipoPas, "AB987654", "Bruno Norte", "bruno.norte@example.invalid", "+51999111222");
        long idCarla = insertarPersona(paisChile, tipoRut, "19876543-2", "Carla Sur", "carla.sur@example.invalid", null);

        // Permisos administrativos en listado y detalle
        mvc.perform(get("/api/personas")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/personas/{id}", idAna)).andExpect(status().isUnauthorized());
        for (String noAdmin : List.of(solicitante, conductor)) {
            mvc.perform(get("/api/personas").header("Authorization", noAdmin))
                    .andExpect(status().isForbidden())
                    .andExpect(header().string("Cache-Control", "no-store"));
            mvc.perform(get("/api/personas/{id}", idAna).header("Authorization", noAdmin))
                    .andExpect(status().isForbidden())
                    .andExpect(header().string("Cache-Control", "no-store"));
        }

        // Modo compatible sin pagina/tamano: arreglo ordenado, sin rutDni completo ni telefono
        String listadoJson = mvc.perform(get("/api/personas").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(6))
                .andExpect(jsonPath("$[0].nombreCompleto").value("Admin Uno"))
                .andExpect(jsonPath("$[1].idPersona").value(idAna))
                .andExpect(jsonPath("$[1].documentoEnmascarado").value("********78-5"))
                .andExpect(jsonPath("$[1].rutDni").doesNotExist())
                .andExpect(jsonPath("$[1].telefono").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        assertFalse(listadoJson.contains("12.345.678-5"));
        assertFalse(listadoJson.contains("+56988887777"));
        assertFalse(listadoJson.contains("AB987654"));

        // Filtro por q (documento sin puntos), nombre con comodines LIKE escapados, correo, pais, tipo y conUsuario
        mvc.perform(get("/api/personas").param("q", "12345678-5").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].idPersona").value(idAna));

        mvc.perform(get("/api/personas").param("nombre", "100%_").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].idPersona").value(idAna));

        mvc.perform(get("/api/personas").param("email", "BRUNO.NORTE").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].idPersona").value(idBruno));

        mvc.perform(get("/api/personas").param("documento", "ab9876").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].idPersona").value(idBruno))
                .andExpect(jsonPath("$[0].documentoEnmascarado").value("****7654"));

        mvc.perform(get("/api/personas")
                        .param("paisDocumentoId", Long.toString(paisChile))
                        .param("tipoDocumentoId", Long.toString(tipoRut))
                        .header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].idPersona").value(idAna))
                .andExpect(jsonPath("$[1].idPersona").value(idCarla));

        mvc.perform(get("/api/personas").param("conUsuario", "false").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].idPersona").value(idAna))
                .andExpect(jsonPath("$[1].idPersona").value(idBruno))
                .andExpect(jsonPath("$[2].idPersona").value(idCarla));

        mvc.perform(get("/api/personas").param("conUsuario", "true").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));

        // Paginacion con pagina y tamano
        mvc.perform(get("/api/personas")
                        .param("conUsuario", "false")
                        .param("pagina", "0")
                        .param("tamano", "2")
                        .header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.personas.length()").value(2))
                .andExpect(jsonPath("$.personas[0].idPersona").value(idAna))
                .andExpect(jsonPath("$.personas[0].rutDni").doesNotExist())
                .andExpect(jsonPath("$.personas[0].telefono").doesNotExist())
                .andExpect(jsonPath("$.personas[1].idPersona").value(idBruno))
                .andExpect(jsonPath("$.pagina").value(0))
                .andExpect(jsonPath("$.tamano").value(2))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.totalPaginas").value(2))
                .andExpect(jsonPath("$.hayMas").value(true));

        mvc.perform(get("/api/personas")
                        .param("conUsuario", "false")
                        .param("pagina", "1")
                        .param("tamano", "2")
                        .header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.personas.length()").value(1))
                .andExpect(jsonPath("$.personas[0].idPersona").value(idCarla))
                .andExpect(jsonPath("$.hayMas").value(false));

        // Solo pagina (tamano defecto 20) y solo tamano (pagina 0)
        mvc.perform(get("/api/personas").param("pagina", "0").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tamano").value(20))
                .andExpect(jsonPath("$.total").value(6))
                .andExpect(jsonPath("$.hayMas").value(false));

        mvc.perform(get("/api/personas").param("tamano", "2").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pagina").value(0))
                .andExpect(jsonPath("$.tamano").value(2))
                .andExpect(jsonPath("$.hayMas").value(true));

        // Consulta puntual GET /api/personas/{id} expone detalle completo solo a ADMIN
        mvc.perform(get("/api/personas/{id}", idAna).header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.idPersona").value(idAna))
                .andExpect(jsonPath("$.rutDni").value("12.345.678-5"))
                .andExpect(jsonPath("$.telefono").value("+56988887777"))
                .andExpect(jsonPath("$.paisDocumento").value("Chile Personas"))
                .andExpect(jsonPath("$.tipoDocumento").value("RUT_P"));

        mvc.perform(get("/api/personas/999999").header("Authorization", admin))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.error").value("Persona no encontrada"));

        // Parametros invalidos -> 400 sin filtrar detalles internos
        for (var req : List.of(
                get("/api/personas").param("pagina", "-1"),
                get("/api/personas").param("tamano", "0"),
                get("/api/personas").param("tamano", "51"),
                get("/api/personas").param("pagina", "abc"),
                get("/api/personas").param("paisDocumentoId", "0"),
                get("/api/personas").param("tipoDocumentoId", "-2"),
                get("/api/personas").param("q", "a".repeat(151)),
                get("/api/personas").param("documento", "1".repeat(31)),
                get("/api/personas/0"),
                get("/api/personas/no-numerico"))) {
            String errorBody = mvc.perform(req.header("Authorization", admin))
                    .andExpect(status().isBadRequest())
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.error").isNotEmpty())
                    .andReturn().getResponse().getContentAsString();
            assertFalse(errorBody.contains("Exception"));
            assertFalse(errorBody.contains("trace"));
        }

        // Sesion revocada deja de autorizar listado
        mvc.perform(post("/api/auth/logout").header("Authorization", admin)).andExpect(status().isOk());
        mvc.perform(get("/api/personas").header("Authorization", admin)).andExpect(status().isUnauthorized());
    }

    @Test
    void cabecerasSeguridadManejoErroresYActuatorOperativo() throws Exception {
        String admin = iniciarSesion("ADMINISTRADOR", "Admin Monitoreo", "44444444-4", "adm.mon@example.invalid", null);
        String solicitante = iniciarSesion("SOLICITANTE", "Sol Monitoreo", "55555555-5", "sol.mon@example.invalid", null);

        // Cabeceras de seguridad HTTP en respuestas exitosas y de error
        mvc.perform(get("/api/personas").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"))
                .andExpect(header().string("Permissions-Policy", "geolocation=(), microphone=(), camera=()"));

        mvc.perform(get("/api/usuarios").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"));

        mvc.perform(get("/api/personas"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(jsonPath("$.error").value("No autorizado"));

        // Actuator health/liveness/readiness: publicos para sondas, sin detalles internos
        for (String rutaSalud : List.of("/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness")) {
            String body = mvc.perform(get(rutaSalud))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"))
                    .andExpect(jsonPath("$.components").doesNotExist())
                    .andExpect(jsonPath("$.details").doesNotExist())
                    .andReturn().getResponse().getContentAsString();
            assertFalse(body.contains("jdbc"));
            assertFalse(body.contains("H2"));
        }

        // Actuator metrics: exige ROLE_ADMINISTRADOR
        mvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/metrics").header("Authorization", solicitante)).andExpect(status().isForbidden());
        mvc.perform(get("/actuator/metrics").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.names").isArray());
        mvc.perform(get("/actuator/metrics/jvm.memory.used").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("jvm.memory.used"));

        // Endpoints sensibles de Actuator bloqueados incluso para administradores
        for (String bloqueado : List.of("/actuator/env", "/actuator/beans", "/actuator/heapdump", "/actuator/mappings")) {
            mvc.perform(get(bloqueado)).andExpect(status().isUnauthorized());
            mvc.perform(get(bloqueado).header("Authorization", admin)).andExpect(status().isForbidden());
        }
    }

    @Test
    void redaccionDeDatosSensiblesEnDtosYLogs() {
        assertEquals("******78-5", PersonaResumen.enmascararDocumento("12345678-5"));
        assertEquals("********78-5", PersonaResumen.enmascararDocumento("12.345.678-5"));
        assertEquals("***-1", PersonaResumen.enmascararDocumento("MIG-1"));
        assertEquals("****", PersonaResumen.enmascararDocumento("P1"));
        assertEquals("****", PersonaResumen.enmascararDocumento("1234"));
        assertEquals("", PersonaResumen.enmascararDocumento(" "));
        assertEquals("", PersonaResumen.enmascararDocumento(null));
        assertNotEquals("12345678-5", PersonaResumen.enmascararDocumento("12345678-5"));

        var resumen = new PersonaResumen(10L, "Nombre Secreto", "privado@example.invalid",
                1L, "Chile", 2L, "RUT", "******78-5", LocalDateTime.now());
        assertFalse(resumen.toString().contains("Nombre Secreto"));
        assertFalse(resumen.toString().contains("privado@example.invalid"));

        var detalle = new PersonaDetalle(10L, "Nombre Secreto", "privado@example.invalid",
                "+56912345678", "12345678-5", 1L, "Chile", 2L, "RUT", LocalDateTime.now());
        assertFalse(detalle.toString().contains("12345678-5"));
        assertFalse(detalle.toString().contains("+56912345678"));
        assertFalse(detalle.toString().contains("privado@example.invalid"));

        var cfg = new AltaInicialAdminService.Configuracion(
                "admin.secreto@example.invalid", "ClaveMuySecreta!", "Admin Secreto",
                "12.345.678-5", "Chile", "RUT", "+56911112222");
        assertFalse(cfg.toString().contains("admin.secreto@example.invalid"));
        assertFalse(cfg.toString().contains("ClaveMuySecreta!"));
        assertFalse(cfg.toString().contains("12.345.678-5"));
        assertFalse(cfg.toString().contains("Admin Secreto"));

        var tokenReq = new IdentidadController.TokenRequest("tokensecreto123", "ClaveSecreta123");
        assertFalse(tokenReq.toString().contains("tokensecreto123"));
        assertFalse(tokenReq.toString().contains("ClaveSecreta123"));
    }

    @Test
    void logDeBootstrapNoExponeCorreoNiCredenciales(
            @Autowired AltaInicialAdminService altaInicial) {
        Logger logger = (Logger) LoggerFactory.getLogger(AltaInicialAdminService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            var resultado = altaInicial.ejecutar(true, new AltaInicialAdminService.Configuracion(
                    "bootstrap.nolog@example.invalid",
                    "SuperSecretPass2026!",
                    "Bootstrap Sin Log",
                    "12.345.678-5",
                    "Chile",
                    "RUT",
                    "+56900001111"));
            assertEquals(AltaInicialAdminService.Resultado.CREADO, resultado);
            String logs = appender.list.stream()
                    .map(ILoggingEvent::getFormattedMessage)
                    .reduce("", (a, b) -> a + "\n" + b);
            assertTrue(logs.contains("usuarioId="));
            assertFalse(logs.contains("bootstrap.nolog@example.invalid"));
            assertFalse(logs.contains("SuperSecretPass2026!"));
            assertFalse(logs.contains("12345678-5"));
            assertFalse(logs.contains("+56900001111"));
        } finally {
            logger.detachAppender(appender);
        }
    }

    private long asegurarPais(String nombre) {
        jdbc.update("MERGE INTO paises (nombre_pais) KEY (nombre_pais) VALUES (?)", nombre);
        return jdbc.queryForObject("SELECT id_pais FROM paises WHERE nombre_pais = ?", Long.class, nombre);
    }

    private long asegurarTipoDocumento(String codigo) {
        jdbc.update("MERGE INTO tipos_documento (codigo_tipo) KEY (codigo_tipo) VALUES (?)", codigo);
        return jdbc.queryForObject("SELECT id_tipo_documento FROM tipos_documento WHERE codigo_tipo = ?", Long.class, codigo);
    }

    private long insertarPersona(long paisId, long tipoId, String rutDni, String nombre, String email, String telefono) {
        jdbc.update("""
                INSERT INTO personas (pais_documento_id, tipo_documento_id, rut_dni, nombre_completo, telefono, email, fecha_creacion)
                VALUES (?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                """, paisId, tipoId, rutDni, nombre, telefono, email);
        return jdbc.queryForObject("SELECT id_persona FROM personas WHERE email = ?", Long.class, email);
    }

    private String iniciarSesion(String rol, String nombre, String documento, String email, String telefono) throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        jdbc.update("MERGE INTO roles (nombre_rol) KEY (nombre_rol) VALUES (?)", rol);
        long pais = asegurarPais("Pais " + suffix);
        long tipo = asegurarTipoDocumento("T" + suffix);
        long rolId = jdbc.queryForObject("SELECT id_rol FROM roles WHERE nombre_rol = ?", Long.class, rol);
        long personaId = insertarPersona(pais, tipo, documento, nombre, email, telefono);
        jdbc.update("INSERT INTO usuarios (persona_id, rol_id, password, activo) VALUES (?, ?, ?, 1)",
                personaId, rolId, new BCryptPasswordEncoder().encode("password"));
        String body = mvc.perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"email\":\"" + email + "\",\"password\":\"password\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(body).get("accessToken").asString();
    }
}
